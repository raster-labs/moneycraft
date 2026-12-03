-- flyway:executeInTransaction=false
-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 7 Banking & OCR Concurrent Indexes
-- Stream: db/migration/V018__wave7_banking_concurrent_indexes.sql
-- Scope: Non-blocking concurrent indexes on pre-existing tables (W7-DB-003):
--   1. idx_mc_bank_stmt_import_sha: Idempotent SHA-256 bank statement dedup
--   2. idx_mc_journal_ocr_doc: Bidirectional voucher <-> OCR provenance lookup
--   3. idx_mc_imported_doc_dup_inv: Case-insensitive OCR duplicate invoice lookup
--   4. idx_mc_bank_stmt_line_created_journal: Statement line -> voucher lookup
--   5. idx_mc_brs_match_state: Potential Matches 4-bucket state lookup
--   6. idx_mc_cheque_leaf_bank_status: Per-bank 7-bucket Cheque Register lookup
-- Pattern: Zero-Downtime Expand-and-Contract (DDL-003)
-- ============================================================================

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_bank_stmt_import_sha
    ON mc_bank_statement_import (company_id, bank_ledger_id, file_sha256);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_journal_ocr_doc
    ON mc_journal (company_id, ocr_document_id)
    WHERE ocr_document_id IS NOT NULL;

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_imported_doc_dup_inv
    ON mc_imported_doc_staging (company_id, lower(extracted_invoice_no))
    WHERE extracted_invoice_no IS NOT NULL;

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_bank_stmt_line_created_journal
    ON mc_bank_statement_line (company_id, created_journal_id)
    WHERE created_journal_id IS NOT NULL;

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_brs_match_state
    ON mc_brs_match (company_id, match_state, reconciled_at DESC);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_cheque_leaf_bank_status
    ON mc_cheque_leaf (company_id, bank_ledger_id, status, leaf_seq);
