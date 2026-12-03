SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 7 Connected Banking Bank-Ledger Mapping on Authority
-- Integration Profiles (W7-DB-004 / WF-VAULT-002 / WF-VAULT-004)
-- Stream: db/authority-migration/V004__authority_wave7_connected_banking_ledger_mapping.sql
-- Scope: Add nullable mapped_bank_ledger_id and mapped_bank_ledger_name to
--        ma_gov_integration_profile (logical cross-cluster reference to
--        Business DB mc_ledger preserving Dual-PG18 trust boundary FND-DATA-070).
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

ALTER TABLE ma_gov_integration_profile
    ADD COLUMN IF NOT EXISTS mapped_bank_ledger_id uuid,
    ADD COLUMN IF NOT EXISTS mapped_bank_ledger_name varchar(160);
