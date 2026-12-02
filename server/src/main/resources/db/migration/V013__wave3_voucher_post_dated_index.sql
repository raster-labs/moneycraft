-- flyway:executeInTransaction=false
-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 3 Post-Dated Voucher Partial Index (Concurrent)
-- Stream: db/migration/V013__wave3_voucher_post_dated_index.sql
-- Scope: Non-blocking concurrent partial index on mc_journal (GAP-W3-SRV-003)
-- Pattern: Zero-Downtime Expand-and-Contract (DDL-003)
-- ============================================================================

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_journal_post_dated
    ON mc_journal (company_id, voucher_date)
    WHERE is_post_dated = true;
