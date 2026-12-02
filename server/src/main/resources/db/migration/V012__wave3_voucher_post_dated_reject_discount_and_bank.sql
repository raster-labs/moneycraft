SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 3 Voucher Engine Parity Expand-and-Contract Migration
-- Stream: db/migration/V012__wave3_voucher_post_dated_reject_discount_and_bank.sql
-- Scope:
--   1. mc_journal rejection metadata, chk_mc_journal_status ('REJECTED'),
--      chk_mc_journal_four_eyes non-normal posting fix, and mc_edit_log_version
--      operation expansion ('APPROVE', 'REJECT') (GAP-W3-SRV-001)
--   2. mc_journal.is_post_dated persisted flag, deferred balance trigger
--      fn_assert_journal_balanced() & security-invoker report views (GAP-W3-SRV-003)
--   3. mc_inventory_allocation.discount_amount (MCJ1-DATA-01 exact numeric) &
--      accounting_ledger_id composite tenant FK (GAP-W3-SRV-005)
--   4. mc_bank_allocation.bank_name & chk_mc_bank_alloc_txn_type superset
--      adding E_FUND_TRANSFER (+ DD, CASH, ECS, ATM) (GAP-W3-SRV-006)
--   5. Deduplicate Memorandum vs Purchase Order Ctrl+F9 shortcut seed in
--      existing companies and fn_mc_seed_company_accounting_defaults() (GAP-W3-SRV-007)
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

-- 1. GAP-W3-SRV-001: Voucher Rejection Metadata, Status & Four-Eyes Governance
ALTER TABLE mc_journal
    ADD COLUMN IF NOT EXISTS rejected_by uuid,
    ADD COLUMN IF NOT EXISTS rejected_at timestamptz(6),
    ADD COLUMN IF NOT EXISTS rejection_reason text;

ALTER TABLE mc_journal
    DROP CONSTRAINT IF EXISTS fk_mc_journal_rejected_by;

ALTER TABLE mc_journal
    ADD CONSTRAINT fk_mc_journal_rejected_by FOREIGN KEY (rejected_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_journal
    VALIDATE CONSTRAINT fk_mc_journal_rejected_by;

ALTER TABLE mc_journal
    DROP CONSTRAINT IF EXISTS chk_mc_journal_status;

ALTER TABLE mc_journal
    ADD CONSTRAINT chk_mc_journal_status CHECK (
        status IN ('DRAFT', 'APPROVED', 'REJECTED', 'POSTED', 'REVERSED', 'CANCELLED')
    ) NOT VALID;

ALTER TABLE mc_journal
    VALIDATE CONSTRAINT chk_mc_journal_status;

-- Preserve strict FOUR_EYES Maker != Checker SoD for NORMAL APPROVED/POSTED vouchers
-- and for checker rejections, while allowing non-posting OPTIONAL/MEMORANDUM/REVERSING_JOURNAL
-- vouchers on FOUR_EYES voucher types without requiring approved_by.
ALTER TABLE mc_journal
    DROP CONSTRAINT IF EXISTS chk_mc_journal_four_eyes;

ALTER TABLE mc_journal
    ADD CONSTRAINT chk_mc_journal_four_eyes CHECK (
        (
            approval_policy <> 'FOUR_EYES'
            OR posting_nature <> 'NORMAL'
            OR status NOT IN ('APPROVED', 'POSTED')
            OR (approved_by IS NOT NULL AND approved_by <> created_by)
        )
        AND (rejected_by IS NULL OR rejected_by <> created_by)
    ) NOT VALID;

ALTER TABLE mc_journal
    VALIDATE CONSTRAINT chk_mc_journal_four_eyes;

-- Expand MCA Edit Log operation CHECK as a strict superset for approval/rejection audit entries
-- while preserving append-only triggers and mc_app_runtime privilege revocations.
ALTER TABLE mc_edit_log_version
    DROP CONSTRAINT IF EXISTS chk_mc_edit_log_operation;

ALTER TABLE mc_edit_log_version
    ADD CONSTRAINT chk_mc_edit_log_operation CHECK (
        operation IN ('CREATE', 'ALTER', 'CANCEL', 'DELETE', 'MIGRATE_IN', 'APPROVE', 'REJECT')
    ) NOT VALID;

ALTER TABLE mc_edit_log_version
    VALIDATE CONSTRAINT chk_mc_edit_log_operation;

-- 2. GAP-W3-SRV-003: Persisted Post-Dated Voucher Flag (Metadata-Only Default in PG18)
-- Note: Concurrent partial index idx_mc_journal_post_dated is placed in dedicated
-- non-transactional migration V013__wave3_voucher_post_dated_index.sql per DDL-003.
ALTER TABLE mc_journal
    ADD COLUMN IF NOT EXISTS is_post_dated boolean NOT NULL DEFAULT false;

-- Upgrade deferred double-entry balance trigger function to honor REJECTED status
-- and enforce zero net GL impact while is_post_dated = true.
CREATE OR REPLACE FUNCTION fn_assert_journal_balanced()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    v_company_id uuid;
    v_journal_id uuid;
    v_status varchar(16);
    v_posting_nature varchar(24);
    v_is_post_dated boolean;
    v_period_id uuid;
    v_period_state varchar(16);
    v_posts_entries boolean;
    v_entry_count bigint;
    v_dr_sum numeric;
    v_cr_sum numeric;
    v_unzeroed_ledgers bigint;
BEGIN
    IF TG_TABLE_NAME = 'mc_entry' THEN
        v_company_id := COALESCE(NEW.company_id, OLD.company_id);
        v_journal_id := COALESCE(NEW.journal_id, OLD.journal_id);
    ELSE
        v_company_id := NEW.company_id;
        v_journal_id := NEW.id;
    END IF;

    SELECT j.status, j.posting_nature, j.is_post_dated, j.period_id, vt.posts_accounting_entries
      INTO v_status, v_posting_nature, v_is_post_dated, v_period_id, v_posts_entries
      FROM mc_journal j
      JOIN mc_voucher_type vt
        ON vt.company_id = j.company_id
       AND vt.id = j.voucher_type_id
     WHERE j.company_id = v_company_id
       AND j.id = v_journal_id;

    IF v_status IS NULL THEN
        RAISE EXCEPTION USING
            ERRCODE = '23503',
            MESSAGE = 'MC-ACC-JOURNAL-MISSING: parent mc_journal does not exist for mc_entry';
    END IF;

    SELECT COUNT(*),
           COALESCE(SUM(CASE WHEN e.side = 'DR' THEN e.amount ELSE 0 END), 0),
           COALESCE(SUM(CASE WHEN e.side = 'CR' THEN e.amount ELSE 0 END), 0)
      INTO v_entry_count, v_dr_sum, v_cr_sum
      FROM mc_entry e
     WHERE e.company_id = v_company_id
       AND e.journal_id = v_journal_id;

    -- Non-posting states & exception voucher natures
    IF v_status IN ('DRAFT', 'APPROVED', 'REJECTED')
       OR v_posting_nature IN ('MEMORANDUM', 'REVERSING_JOURNAL')
       OR v_posts_entries = false THEN
        IF v_entry_count > 0 THEN
            RAISE EXCEPTION USING
                ERRCODE = '23514',
                MESSAGE = format(
                    'MC-ACC-NONPOSTING-HAS-ENTRIES: journal %s (status=%s, nature=%s, posts=%s) must not hold GL entries',
                    v_journal_id,
                    v_status,
                    v_posting_nature,
                    v_posts_entries
                );
        END IF;
        RETURN NULL;
    END IF;

    -- OPTIONAL or POST-DATED vouchers: either never posted (0 entries) or compensated to 0 net per ledger
    IF v_posting_nature = 'OPTIONAL' OR v_is_post_dated = true THEN
        IF v_entry_count > 0 THEN
            IF v_entry_count < 2 OR v_dr_sum <> v_cr_sum THEN
                RAISE EXCEPTION USING
                    ERRCODE = '23514',
                    MESSAGE = 'MC-ACC-UNBALANCED-OPTIONAL: optional or post-dated voucher compensation entries are unbalanced';
            END IF;

            SELECT COUNT(*)
              INTO v_unzeroed_ledgers
              FROM (
                  SELECT e.ledger_id
                    FROM mc_entry e
                   WHERE e.company_id = v_company_id
                     AND e.journal_id = v_journal_id
                   GROUP BY e.ledger_id
                  HAVING SUM(CASE WHEN e.side = 'DR' THEN e.amount ELSE -e.amount END) <> 0
              ) residual;

            IF v_unzeroed_ledgers > 0 THEN
                RAISE EXCEPTION USING
                    ERRCODE = '23514',
                    MESSAGE = 'MC-ACC-OPTIONAL-NONZERO-GL: optional or post-dated voucher must net to zero on every ledger';
            END IF;
        END IF;
        RETURN NULL;
    END IF;

    -- CANCELLED vouchers (Alt+X): retains header/voucher_number for GSTR-1 Table 13 while GL impact nets to 0
    IF v_status = 'CANCELLED' THEN
        IF v_entry_count > 0 THEN
            IF v_entry_count < 2 OR v_dr_sum <> v_cr_sum THEN
                RAISE EXCEPTION USING
                    ERRCODE = '23514',
                    MESSAGE = 'MC-ACC-UNBALANCED-CANCEL: cancelled journal compensating entries do not balance';
            END IF;

            SELECT COUNT(*)
              INTO v_unzeroed_ledgers
              FROM (
                  SELECT e.ledger_id
                    FROM mc_entry e
                   WHERE e.company_id = v_company_id
                     AND e.journal_id = v_journal_id
                   GROUP BY e.ledger_id
                  HAVING SUM(CASE WHEN e.side = 'DR' THEN e.amount ELSE -e.amount END) <> 0
              ) residual;

            IF v_unzeroed_ledgers > 0 THEN
                RAISE EXCEPTION USING
                    ERRCODE = '23514',
                    MESSAGE = 'MC-ACC-CANCEL-NONZERO-GL: cancelled journal must have zero net GL balance across every ledger';
            END IF;
        END IF;
        RETURN NULL;
    END IF;

    -- REVERSED vouchers: original balanced entries remain intact
    IF v_status = 'REVERSED' THEN
        IF v_entry_count < 2 OR v_dr_sum <> v_cr_sum OR v_dr_sum <= 0 THEN
            RAISE EXCEPTION USING
                ERRCODE = '23514',
                MESSAGE = 'MC-ACC-UNBALANCED-REVERSED: reversed journal entries violate double-entry balance';
        END IF;
        RETURN NULL;
    END IF;

    -- POSTED + NORMAL accounting voucher (non-post-dated): enforce strict double-entry & OPEN period
    IF v_status = 'POSTED' AND v_posting_nature = 'NORMAL' AND v_is_post_dated = false AND v_posts_entries = true THEN
        SELECT p.state
          INTO v_period_state
          FROM mc_period p
         WHERE p.company_id = v_company_id
           AND p.id = v_period_id;

        IF v_period_state IS DISTINCT FROM 'OPEN' THEN
            RAISE EXCEPTION USING
                ERRCODE = '55000',
                MESSAGE = format('MC-ACC-PERIOD-NOT-OPEN: posted journal period state is %s (expected OPEN)', v_period_state);
        END IF;

        IF v_entry_count < 2 THEN
            RAISE EXCEPTION USING
                ERRCODE = '23514',
                MESSAGE = format('MC-ACC-MIN-TWO-ENTRIES: posted journal %s has %s entries (minimum 2 required)', v_journal_id, v_entry_count);
        END IF;

        IF v_dr_sum <> v_cr_sum THEN
            RAISE EXCEPTION USING
                ERRCODE = '23514',
                MESSAGE = format('MC-ACC-UNBALANCED-JOURNAL: journal %s DR (%s) <> CR (%s)', v_journal_id, v_dr_sum, v_cr_sum);
        END IF;

        IF v_dr_sum <= 0 THEN
            RAISE EXCEPTION USING
                ERRCODE = '23514',
                MESSAGE = format('MC-ACC-ZERO-SUM-JOURNAL: journal %s total DR/CR must be strictly > 0', v_journal_id);
        END IF;
    END IF;

    RETURN NULL;
END;
$$;

-- Exclude unmatured post-dated vouchers from open bills & statutory GSTR views
-- while preserving identical column signatures and security_invoker RLS enforcement.
CREATE OR REPLACE VIEW vw_mc_open_bill_balances WITH (security_invoker = true) AS
SELECT
    ba.company_id,
    ba.ledger_id,
    l.name AS party_ledger_name,
    ba.bill_name,
    MIN(j.voucher_date) FILTER (WHERE ba.allocation_type IN ('NEW_REF', 'ADVANCE')) AS bill_date,
    MAX(ba.due_date) FILTER (WHERE ba.allocation_type IN ('NEW_REF', 'ADVANCE')) AS due_date,
    COALESCE(SUM(CASE WHEN ba.side = 'DR' THEN ba.amount ELSE 0::numeric END), 0::numeric) AS total_dr,
    COALESCE(SUM(CASE WHEN ba.side = 'CR' THEN ba.amount ELSE 0::numeric END), 0::numeric) AS total_cr,
    ABS(
        COALESCE(SUM(CASE WHEN ba.side = 'DR' THEN ba.amount ELSE -ba.amount END), 0::numeric)
    ) AS pending_amount,
    CASE
        WHEN SUM(CASE WHEN ba.side = 'DR' THEN ba.amount ELSE -ba.amount END) >= 0 THEN 'DR'
        ELSE 'CR'
    END AS pending_side,
    COALESCE(SUM(ba.unadjusted_forex_delta) FILTER (WHERE ba.forex_swept_journal_id IS NULL), 0::numeric) AS unadjusted_forex_delta
FROM mc_bill_allocation ba
JOIN mc_journal j
  ON j.company_id = ba.company_id
 AND j.id = ba.journal_id
JOIN mc_ledger l
  ON l.company_id = ba.company_id
 AND l.id = ba.ledger_id
WHERE j.status = 'POSTED'
  AND j.posting_nature = 'NORMAL'
  AND j.is_post_dated = false
  AND ba.allocation_type IN ('NEW_REF', 'AGST_REF', 'ADVANCE')
GROUP BY ba.company_id, ba.ledger_id, l.name, ba.bill_name
HAVING SUM(CASE WHEN ba.side = 'DR' THEN ba.amount ELSE -ba.amount END) <> 0;

CREATE OR REPLACE VIEW vw_mc_gstr1_document_summary WITH (security_invoker = true) AS
SELECT
    j.company_id,
    j.period_id,
    j.company_gstin_id,
    j.voucher_type_id,
    vt.name AS voucher_type_name,
    vt.base_category,
    MIN(j.voucher_number) FILTER (WHERE j.voucher_number IS NOT NULL) AS from_serial_no,
    MAX(j.voucher_number) FILTER (WHERE j.voucher_number IS NOT NULL) AS to_serial_no,
    COUNT(*) FILTER (WHERE j.status IN ('POSTED', 'REVERSED', 'CANCELLED') AND j.posting_nature = 'NORMAL' AND j.is_post_dated = false) AS total_number,
    COUNT(*) FILTER (WHERE j.status = 'CANCELLED' AND j.posting_nature = 'NORMAL' AND j.is_post_dated = false) AS cancelled_count,
    COUNT(*) FILTER (WHERE j.status IN ('POSTED', 'REVERSED') AND j.posting_nature = 'NORMAL' AND j.is_post_dated = false) AS net_issued_count
FROM mc_journal j
JOIN mc_voucher_type vt
  ON vt.company_id = j.company_id
 AND vt.id = j.voucher_type_id
WHERE j.voucher_number IS NOT NULL
  AND j.is_post_dated = false
GROUP BY j.company_id, j.period_id, j.company_gstin_id, j.voucher_type_id, vt.name, vt.base_category;

CREATE OR REPLACE VIEW vw_mc_gstr_uncertain_vouchers WITH (security_invoker = true) AS
SELECT DISTINCT
    j.company_id,
    j.id AS journal_id,
    j.period_id,
    j.company_gstin_id,
    j.voucher_type_id,
    j.voucher_number,
    j.voucher_date,
    j.party_ledger_id,
    j.party_gstin,
    CASE
        WHEN EXISTS (
            SELECT 1
              FROM mc_journal_line jl
             WHERE jl.company_id = j.company_id
               AND jl.journal_id = j.id
               AND jl.is_gst_overridden = true
        ) THEN 'MANUAL_TAX_OVERRIDE_MISMATCH'
        WHEN EXISTS (
            SELECT 1
              FROM mc_tax_allocation ta
             WHERE ta.company_id = j.company_id
               AND ta.journal_id = j.id
               AND ta.is_uncertain_transaction = true
        ) THEN 'STATUTORY_VALIDATION_CONFLICT'
        ELSE 'UNCLASSIFIED_DUTY_LEDGER_POSTING'
    END AS uncertain_category
FROM mc_journal j
WHERE j.status = 'POSTED'
  AND j.posting_nature = 'NORMAL'
  AND j.is_post_dated = false
  AND (
      EXISTS (
          SELECT 1
            FROM mc_journal_line jl
           WHERE jl.company_id = j.company_id
             AND jl.journal_id = j.id
             AND jl.is_gst_overridden = true
      )
      OR EXISTS (
          SELECT 1
            FROM mc_tax_allocation ta
           WHERE ta.company_id = j.company_id
             AND ta.journal_id = j.id
             AND ta.is_uncertain_transaction = true
             AND ta.conflict_accepted_by IS NULL
      )
      OR EXISTS (
          SELECT 1
            FROM mc_entry e
            JOIN mc_ledger l
              ON l.company_id = e.company_id
             AND l.id = e.ledger_id
            JOIN mc_account_group g
              ON g.company_id = l.company_id
             AND g.id = l.group_id
           WHERE e.company_id = j.company_id
             AND e.journal_id = j.id
             AND lower(g.name) = 'duties & taxes'
             AND l.tax_type IN ('NONE', 'OTHERS')
      )
  );

-- 3. GAP-W3-SRV-005: mc_inventory_allocation Dual Discount Amount & Per-Item Accounting Ledger
ALTER TABLE mc_inventory_allocation
    ADD COLUMN IF NOT EXISTS discount_amount numeric NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS accounting_ledger_id uuid;

ALTER TABLE mc_inventory_allocation
    DROP CONSTRAINT IF EXISTS chk_mc_inv_alloc_discount_amount;

ALTER TABLE mc_inventory_allocation
    ADD CONSTRAINT chk_mc_inv_alloc_discount_amount CHECK (
        discount_amount >= 0
        AND discount_amount < 1000000000000000000
        AND discount_amount = trunc(discount_amount, 6)
    ) NOT VALID;

ALTER TABLE mc_inventory_allocation
    VALIDATE CONSTRAINT chk_mc_inv_alloc_discount_amount;

ALTER TABLE mc_inventory_allocation
    DROP CONSTRAINT IF EXISTS fk_mc_inv_alloc_acct_ledger;

ALTER TABLE mc_inventory_allocation
    ADD CONSTRAINT fk_mc_inv_alloc_acct_ledger FOREIGN KEY (company_id, accounting_ledger_id)
        REFERENCES mc_ledger (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_inventory_allocation
    VALIDATE CONSTRAINT fk_mc_inv_alloc_acct_ledger;

-- 4. GAP-W3-SRV-006: Counterparty Bank Name & Canonical E_FUND_TRANSFER Bank Allocation Types
ALTER TABLE mc_bank_allocation
    ADD COLUMN IF NOT EXISTS bank_name varchar(160);

ALTER TABLE mc_bank_allocation
    DROP CONSTRAINT IF EXISTS chk_mc_bank_alloc_txn_type;

ALTER TABLE mc_bank_allocation
    ADD CONSTRAINT chk_mc_bank_alloc_txn_type CHECK (
        transaction_type IN (
            'CHEQUE',
            'E_FUND_TRANSFER',
            'NEFT',
            'RTGS',
            'IMPS',
            'UPI',
            'DD',
            'CASH_DEPOSIT',
            'CASH',
            'CARD',
            'ECS_NACH',
            'ECS',
            'ATM',
            'BANK_CHARGES',
            'OTHERS'
        )
    ) NOT VALID;

ALTER TABLE mc_bank_allocation
    VALIDATE CONSTRAINT chk_mc_bank_alloc_txn_type;

-- 5. GAP-W3-SRV-007: Clear Duplicate Ctrl+F9 on Memorandum (Exclusive to Purchase Order)
-- Backfill existing companies safely under RLS bypass save/restore, and update company seed function.
DO $$
DECLARE
    v_prev_bypass text;
BEGIN
    v_prev_bypass := current_setting('app.bypass_rls', true);
    PERFORM set_config('app.bypass_rls', 'on', true);

    UPDATE mc_voucher_type
       SET shortcut_key = NULL,
           updated_at = clock_timestamp()
     WHERE base_category = 'MEMORANDUM'
       AND is_system_voucher_type = true
       AND shortcut_key = 'Ctrl+F9';

    PERFORM set_config('app.bypass_rls', COALESCE(v_prev_bypass, ''), true);
END;
$$;

CREATE OR REPLACE FUNCTION fn_mc_seed_company_accounting_defaults()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    v_prev_company text;
    v_cid uuid := NEW.id;
    v_ccy char(3) := NEW.base_currency_code;
    v_pol varchar(16) := NEW.default_approval_policy;
    v_g_capital uuid := fn_mc_seed_uuid(v_cid, 'group:Capital Account');
    v_g_loans_liab uuid := fn_mc_seed_uuid(v_cid, 'group:Loans (Liability)');
    v_g_curr_liab uuid := fn_mc_seed_uuid(v_cid, 'group:Current Liabilities');
    v_g_curr_assets uuid := fn_mc_seed_uuid(v_cid, 'group:Current Assets');
    v_g_cash_in_hand uuid := fn_mc_seed_uuid(v_cid, 'group:Cash-in-Hand');
BEGIN
    v_prev_company := current_setting('app.current_company_id', true);
    PERFORM set_config('app.current_company_id', v_cid::text, true);

    -- 15 Primary Accounting Groups
    INSERT INTO mc_account_group (
        id, company_id, name, parent_group_id, nature, affects_gross_profit,
        behaves_like_subledger, schedule_iii_line_code, is_system_group, sort_order, master_seq_id
    )
    VALUES
        (v_g_capital, v_cid, 'Capital Account', NULL, 'LIABILITIES', false, false, 'SCH3_SHARE_CAPITAL', true, 10, 1),
        (v_g_loans_liab, v_cid, 'Loans (Liability)', NULL, 'LIABILITIES', false, false, 'SCH3_BORROWINGS', true, 20, 2),
        (v_g_curr_liab, v_cid, 'Current Liabilities', NULL, 'LIABILITIES', false, false, 'SCH3_CURRENT_LIABILITIES', true, 30, 3),
        (fn_mc_seed_uuid(v_cid, 'group:Fixed Assets'), v_cid, 'Fixed Assets', NULL, 'ASSETS', false, false, 'SCH3_PPE_FIXED_ASSETS', true, 40, 4),
        (fn_mc_seed_uuid(v_cid, 'group:Investments'), v_cid, 'Investments', NULL, 'ASSETS', false, false, 'SCH3_INVESTMENTS', true, 50, 5),
        (v_g_curr_assets, v_cid, 'Current Assets', NULL, 'ASSETS', false, false, 'SCH3_CURRENT_ASSETS', true, 60, 6),
        (fn_mc_seed_uuid(v_cid, 'group:Branch / Divisions'), v_cid, 'Branch / Divisions', NULL, 'LIABILITIES', false, false, 'SCH3_INTER_BRANCH', true, 70, 7),
        (fn_mc_seed_uuid(v_cid, 'group:Misc. Expenses (ASSET)'), v_cid, 'Misc. Expenses (ASSET)', NULL, 'ASSETS', false, false, 'SCH3_OTHER_NON_CURRENT_ASSETS', true, 80, 8),
        (fn_mc_seed_uuid(v_cid, 'group:Suspense A/c'), v_cid, 'Suspense A/c', NULL, 'LIABILITIES', false, false, 'SCH3_SUSPENSE', true, 90, 9),
        (fn_mc_seed_uuid(v_cid, 'group:Sales Accounts'), v_cid, 'Sales Accounts', NULL, 'INCOME', true, false, 'SCH3_REVENUE_FROM_OPERATIONS', true, 100, 10),
        (fn_mc_seed_uuid(v_cid, 'group:Purchase Accounts'), v_cid, 'Purchase Accounts', NULL, 'EXPENSES', true, false, 'SCH3_PURCHASES_STOCK_IN_TRADE', true, 110, 11),
        (fn_mc_seed_uuid(v_cid, 'group:Direct Incomes'), v_cid, 'Direct Incomes', NULL, 'INCOME', true, false, 'SCH3_OTHER_OPERATING_REVENUE', true, 120, 12),
        (fn_mc_seed_uuid(v_cid, 'group:Direct Expenses'), v_cid, 'Direct Expenses', NULL, 'EXPENSES', true, false, 'SCH3_DIRECT_EXPENSES', true, 130, 13),
        (fn_mc_seed_uuid(v_cid, 'group:Indirect Incomes'), v_cid, 'Indirect Incomes', NULL, 'INCOME', false, false, 'SCH3_OTHER_INCOME', true, 140, 14),
        (fn_mc_seed_uuid(v_cid, 'group:Indirect Expenses'), v_cid, 'Indirect Expenses', NULL, 'EXPENSES', false, false, 'SCH3_OTHER_EXPENSES', true, 150, 15)
    ON CONFLICT (company_id, lower(name)) DO NOTHING;

    -- 13 Predefined Sub-Groups
    INSERT INTO mc_account_group (
        id, company_id, name, parent_group_id, nature, affects_gross_profit,
        behaves_like_subledger, schedule_iii_line_code, is_system_group, sort_order, master_seq_id
    )
    VALUES
        (fn_mc_seed_uuid(v_cid, 'group:Reserves & Surplus'), v_cid, 'Reserves & Surplus', v_g_capital, 'LIABILITIES', false, false, 'SCH3_RESERVES_AND_SURPLUS', true, 16, 16),
        (fn_mc_seed_uuid(v_cid, 'group:Bank OD A/c'), v_cid, 'Bank OD A/c', v_g_loans_liab, 'LIABILITIES', false, false, 'SCH3_SHORT_TERM_BORROWINGS', true, 21, 17),
        (fn_mc_seed_uuid(v_cid, 'group:Secured Loans'), v_cid, 'Secured Loans', v_g_loans_liab, 'LIABILITIES', false, false, 'SCH3_SECURED_LOANS', true, 22, 18),
        (fn_mc_seed_uuid(v_cid, 'group:Unsecured Loans'), v_cid, 'Unsecured Loans', v_g_loans_liab, 'LIABILITIES', false, false, 'SCH3_UNSECURED_LOANS', true, 23, 19),
        (fn_mc_seed_uuid(v_cid, 'group:Duties & Taxes'), v_cid, 'Duties & Taxes', v_g_curr_liab, 'LIABILITIES', false, false, 'SCH3_STATUTORY_DUES', true, 31, 20),
        (fn_mc_seed_uuid(v_cid, 'group:Provisions'), v_cid, 'Provisions', v_g_curr_liab, 'LIABILITIES', false, false, 'SCH3_PROVISIONS', true, 32, 21),
        (fn_mc_seed_uuid(v_cid, 'group:Sundry Creditors'), v_cid, 'Sundry Creditors', v_g_curr_liab, 'LIABILITIES', false, true, 'SCH3_TRADE_PAYABLES', true, 33, 22),
        (fn_mc_seed_uuid(v_cid, 'group:Stock-in-Hand'), v_cid, 'Stock-in-Hand', v_g_curr_assets, 'ASSETS', false, false, 'SCH3_INVENTORIES', true, 61, 23),
        (fn_mc_seed_uuid(v_cid, 'group:Deposits (Asset)'), v_cid, 'Deposits (Asset)', v_g_curr_assets, 'ASSETS', false, false, 'SCH3_SECURITY_DEPOSITS', true, 62, 24),
        (fn_mc_seed_uuid(v_cid, 'group:Loans & Advances (Asset)'), v_cid, 'Loans & Advances (Asset)', v_g_curr_assets, 'ASSETS', false, false, 'SCH3_LOANS_AND_ADVANCES', true, 63, 25),
        (fn_mc_seed_uuid(v_cid, 'group:Sundry Debtors'), v_cid, 'Sundry Debtors', v_g_curr_assets, 'ASSETS', false, true, 'SCH3_TRADE_RECEIVABLES', true, 64, 26),
        (v_g_cash_in_hand, v_cid, 'Cash-in-Hand', v_g_curr_assets, 'ASSETS', false, false, 'SCH3_CASH_AND_CASH_EQUIVALENTS', true, 65, 27),
        (fn_mc_seed_uuid(v_cid, 'group:Bank Accounts'), v_cid, 'Bank Accounts', v_g_curr_assets, 'ASSETS', false, false, 'SCH3_BANK_BALANCES', true, 66, 28)
    ON CONFLICT (company_id, lower(name)) DO NOTHING;

    -- 2 Canonical System Ledgers (Cash + Profit & Loss A/c)
    INSERT INTO mc_ledger (
        id, company_id, name, group_id, opening_balance, opening_side,
        currency_code, is_system_ledger, active, master_seq_id
    )
    VALUES
        (fn_mc_seed_uuid(v_cid, 'ledger:Cash'), v_cid, 'Cash', v_g_cash_in_hand, 0, 'DR', v_ccy, true, true, 29),
        (fn_mc_seed_uuid(v_cid, 'ledger:Profit & Loss A/c'), v_cid, 'Profit & Loss A/c', NULL, 0, 'CR', v_ccy, true, true, 30)
    ON CONFLICT (company_id, lower(name)) DO NOTHING;

    -- 24 Predefined Voucher Types (Memorandum accessed via F10; Ctrl+F9 exclusive to Purchase Order)
    INSERT INTO mc_voucher_type (
        id, company_id, name, abbreviation, base_category,
        posts_accounting_entries, moves_inventory, default_entry_mode,
        numbering_method, approval_policy, shortcut_key, is_system_voucher_type, master_seq_id
    )
    VALUES
        (fn_mc_seed_uuid(v_cid, 'vchtype:Contra'), v_cid, 'Contra', 'Ctr', 'CONTRA', true, false, 'SINGLE_ENTRY', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'F4', true, 31),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Payment'), v_cid, 'Payment', 'Pymt', 'PAYMENT', true, false, 'SINGLE_ENTRY', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'F5', true, 32),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Receipt'), v_cid, 'Receipt', 'Rcpt', 'RECEIPT', true, false, 'SINGLE_ENTRY', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'F6', true, 33),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Journal'), v_cid, 'Journal', 'Jrnl', 'JOURNAL', true, false, 'AS_VOUCHER', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'F7', true, 34),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Sales'), v_cid, 'Sales', 'Sale', 'SALES', true, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'F8', true, 35),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Purchase'), v_cid, 'Purchase', 'Purc', 'PURCHASE', true, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'F9', true, 36),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Credit Note'), v_cid, 'Credit Note', 'C/Note', 'CREDIT_NOTE', true, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Alt+F6', true, 37),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Debit Note'), v_cid, 'Debit Note', 'D/Note', 'DEBIT_NOTE', true, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Alt+F5', true, 38),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Memorandum'), v_cid, 'Memorandum', 'Memo', 'MEMORANDUM', false, false, 'AS_VOUCHER', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, NULL, true, 39),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Reversing Journal'), v_cid, 'Reversing Journal', 'RevJrnl', 'REVERSING_JOURNAL', false, false, 'AS_VOUCHER', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'F10', true, 40),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Sales Order'), v_cid, 'Sales Order', 'SO', 'SALES_ORDER', false, false, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Ctrl+F8', true, 41),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Purchase Order'), v_cid, 'Purchase Order', 'PO', 'PURCHASE_ORDER', false, false, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Ctrl+F9', true, 42),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Job Work Out Order'), v_cid, 'Job Work Out Order', 'JWOut', 'JOB_WORK_OUT_ORDER', false, false, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Ctrl+J', true, 43),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Job Work In Order'), v_cid, 'Job Work In Order', 'JWIn', 'JOB_WORK_IN_ORDER', false, false, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Alt+J', true, 44),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Delivery Note'), v_cid, 'Delivery Note', 'DelyNote', 'DELIVERY_NOTE', false, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Alt+F8', true, 45),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Receipt Note'), v_cid, 'Receipt Note', 'RcptNote', 'RECEIPT_NOTE', false, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Alt+F9', true, 46),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Rejections In'), v_cid, 'Rejections In', 'RejIn', 'REJECTIONS_IN', false, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Ctrl+F6', true, 47),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Rejections Out'), v_cid, 'Rejections Out', 'RejOut', 'REJECTIONS_OUT', false, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Ctrl+F5', true, 48),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Stock Journal'), v_cid, 'Stock Journal', 'StkJrnl', 'STOCK_JOURNAL', false, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Alt+F7', true, 49),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Physical Stock'), v_cid, 'Physical Stock', 'PhyStk', 'PHYSICAL_STOCK', false, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Ctrl+F7', true, 50),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Material In'), v_cid, 'Material In', 'MatIn', 'MATERIAL_IN', false, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, NULL, true, 51),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Material Out'), v_cid, 'Material Out', 'MatOut', 'MATERIAL_OUT', false, true, 'ITEM_INVOICE', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, NULL, true, 52),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Attendance'), v_cid, 'Attendance', 'Attd', 'ATTENDANCE', false, false, 'AS_VOUCHER', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, NULL, true, 53),
        (fn_mc_seed_uuid(v_cid, 'vchtype:Payroll'), v_cid, 'Payroll', 'Pyrl', 'PAYROLL', true, false, 'AS_VOUCHER', 'AUTOMATIC_RETAIN_NUMBERS', v_pol, 'Ctrl+F4', true, 54)
    ON CONFLICT (company_id, lower(name)) DO NOTHING;

    UPDATE mc_company
       SET next_master_seq_id = GREATEST(next_master_seq_id, 60)
     WHERE id = v_cid;

    PERFORM set_config('app.current_company_id', COALESCE(v_prev_company, ''), true);
    RETURN NEW;
END;
$$;
