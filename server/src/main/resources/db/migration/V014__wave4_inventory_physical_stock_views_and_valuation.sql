SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 4 Inventory Supply Chain, Physical Stock, Views &
-- Valuation Expand-and-Contract Migration
-- Stream: db/migration/V014__wave4_inventory_physical_stock_views_and_valuation.sql
-- Scope:
--   1. mc_inventory_allocation: widen chk_mc_inv_alloc_qty to allow actual_qty >= 0
--      and billed_qty >= 0 (Physical Stock count 0 & zero-delta count rows), plus
--      nullable physical_counted_qty, book_qty_before, variance_qty & due_on_date
--      (GAP-W4-SRV-001, GAP-W4-SRV-002)
--   2. mc_journal & mc_voucher_type: widen chk_mc_journal_persisted_view and
--      chk_mc_voucher_type_entry_mode with 'STOCK_JOURNAL' & 'MANUFACTURING_JOURNAL',
--      plus nullable mc_journal.bom_id (composite tenant FK -> mc_bom) and
--      manufacturing_additional_costs jsonb (GAP-W4-SRV-004)
--   3. mc_stock_item: widen chk_mc_stock_item_costing (AVG_COST_MONTHLY,
--      FIFO_ANNUAL, LIFO, STANDARD_COST) and chk_mc_stock_item_market_val
--      (STD_SELLING_PRICE, LOWER_OF_COST_OR_NRV, MARK_TO_MARKET, NONE), plus
--      nullable nrv_unit_price exact fixed-point numeric (GAP-W4-SRV-005)
--   4. mc_order_line_fulfillment: preserve existing preclosed_qty, preclose_reason,
--      and due_on_date from V005, and add nullable preclose_date, preclosed_at,
--      and preclosed_by audit columns (GAP-W4-SRV-002)
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

-- 1. GAP-W4-SRV-001 & GAP-W4-SRV-002: mc_inventory_allocation Physical Stock
--    Zero-Count Support, Variance Metadata & Line-Level Order Due Date
ALTER TABLE mc_inventory_allocation
    ADD COLUMN IF NOT EXISTS physical_counted_qty numeric,
    ADD COLUMN IF NOT EXISTS book_qty_before numeric,
    ADD COLUMN IF NOT EXISTS variance_qty numeric,
    ADD COLUMN IF NOT EXISTS due_on_date date;

ALTER TABLE mc_inventory_allocation
    DROP CONSTRAINT IF EXISTS chk_mc_inv_alloc_qty;

ALTER TABLE mc_inventory_allocation
    ADD CONSTRAINT chk_mc_inv_alloc_qty CHECK (
        actual_qty >= 0 AND actual_qty < 1000000000000000000 AND actual_qty = trunc(actual_qty, 6)
        AND billed_qty >= 0 AND billed_qty < 1000000000000000000 AND billed_qty = trunc(billed_qty, 6)
    ) NOT VALID;

ALTER TABLE mc_inventory_allocation
    VALIDATE CONSTRAINT chk_mc_inv_alloc_qty;

ALTER TABLE mc_inventory_allocation
    DROP CONSTRAINT IF EXISTS chk_mc_inv_alloc_physical_qty;

ALTER TABLE mc_inventory_allocation
    ADD CONSTRAINT chk_mc_inv_alloc_physical_qty CHECK (
        (
            physical_counted_qty IS NULL
            OR (
                physical_counted_qty >= 0
                AND physical_counted_qty < 1000000000000000000
                AND physical_counted_qty = trunc(physical_counted_qty, 6)
            )
        )
        AND (
            book_qty_before IS NULL
            OR (
                abs(book_qty_before) < 1000000000000000000
                AND book_qty_before = trunc(book_qty_before, 6)
            )
        )
        AND (
            variance_qty IS NULL
            OR (
                abs(variance_qty) < 1000000000000000000
                AND variance_qty = trunc(variance_qty, 6)
            )
        )
    ) NOT VALID;

ALTER TABLE mc_inventory_allocation
    VALIDATE CONSTRAINT chk_mc_inv_alloc_physical_qty;

-- 2. GAP-W4-SRV-004: Stock Journal & Manufacturing Journal Persisted Views
--    Plus BOM Reference & Additional Manufacturing Costs on mc_journal
ALTER TABLE mc_journal
    DROP CONSTRAINT IF EXISTS chk_mc_journal_persisted_view;

ALTER TABLE mc_journal
    ADD CONSTRAINT chk_mc_journal_persisted_view CHECK (
        persisted_view IN (
            'ITEM_INVOICE',
            'ACCOUNTING_INVOICE',
            'AS_VOUCHER',
            'SINGLE_ENTRY',
            'STOCK_JOURNAL',
            'MANUFACTURING_JOURNAL'
        )
    ) NOT VALID;

ALTER TABLE mc_journal
    VALIDATE CONSTRAINT chk_mc_journal_persisted_view;

ALTER TABLE mc_voucher_type
    DROP CONSTRAINT IF EXISTS chk_mc_voucher_type_entry_mode;

ALTER TABLE mc_voucher_type
    ADD CONSTRAINT chk_mc_voucher_type_entry_mode CHECK (
        default_entry_mode IN (
            'SINGLE_ENTRY',
            'DOUBLE_ENTRY',
            'ITEM_INVOICE',
            'ACCOUNTING_INVOICE',
            'AS_VOUCHER',
            'STOCK_JOURNAL',
            'MANUFACTURING_JOURNAL'
        )
    ) NOT VALID;

ALTER TABLE mc_voucher_type
    VALIDATE CONSTRAINT chk_mc_voucher_type_entry_mode;

ALTER TABLE mc_journal
    ADD COLUMN IF NOT EXISTS bom_id uuid,
    ADD COLUMN IF NOT EXISTS manufacturing_additional_costs jsonb;

ALTER TABLE mc_journal
    DROP CONSTRAINT IF EXISTS fk_mc_journal_bom;

ALTER TABLE mc_journal
    ADD CONSTRAINT fk_mc_journal_bom FOREIGN KEY (company_id, bom_id)
        REFERENCES mc_bom (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_journal
    VALIDATE CONSTRAINT fk_mc_journal_bom;

ALTER TABLE mc_journal
    DROP CONSTRAINT IF EXISTS chk_mc_journal_mfg_addl_costs;

ALTER TABLE mc_journal
    ADD CONSTRAINT chk_mc_journal_mfg_addl_costs CHECK (
        manufacturing_additional_costs IS NULL
        OR jsonb_typeof(manufacturing_additional_costs) = 'array'
    ) NOT VALID;

ALTER TABLE mc_journal
    VALIDATE CONSTRAINT chk_mc_journal_mfg_addl_costs;

-- 3. GAP-W4-SRV-005: mc_stock_item Costing Methods, Market Valuation & NRV Price
--    Note: costing_method varchar(24) and market_valuation_method varchar(24)
--    already exist from V005; all widened literals are <= 20 chars (zero type rewrite).
ALTER TABLE mc_stock_item
    DROP CONSTRAINT IF EXISTS chk_mc_stock_item_costing;

ALTER TABLE mc_stock_item
    ADD CONSTRAINT chk_mc_stock_item_costing CHECK (
        costing_method IN (
            'AVG_COST',
            'AVG_COST_MONTHLY',
            'FIFO',
            'FIFO_ANNUAL',
            'FIFO_PERPETUAL',
            'LIFO',
            'LIFO_ANNUAL',
            'LIFO_PERPETUAL',
            'LAST_PURCHASE_COST',
            'STD_COST',
            'STANDARD_COST',
            'AT_ZERO_COST'
        )
    ) NOT VALID;

ALTER TABLE mc_stock_item
    VALIDATE CONSTRAINT chk_mc_stock_item_costing;

ALTER TABLE mc_stock_item
    DROP CONSTRAINT IF EXISTS chk_mc_stock_item_market_val;

ALTER TABLE mc_stock_item
    ADD CONSTRAINT chk_mc_stock_item_market_val CHECK (
        market_valuation_method IN (
            'AVG_PRICE',
            'LAST_SALE_PRICE',
            'STD_PRICE',
            'STD_SELLING_PRICE',
            'AT_ZERO_PRICE',
            'LOWER_OF_COST_OR_NRV',
            'MARK_TO_MARKET',
            'NONE'
        )
    ) NOT VALID;

ALTER TABLE mc_stock_item
    VALIDATE CONSTRAINT chk_mc_stock_item_market_val;

ALTER TABLE mc_stock_item
    ADD COLUMN IF NOT EXISTS nrv_unit_price numeric;

ALTER TABLE mc_stock_item
    DROP CONSTRAINT IF EXISTS chk_mc_stock_item_nrv_unit_price;

ALTER TABLE mc_stock_item
    ADD CONSTRAINT chk_mc_stock_item_nrv_unit_price CHECK (
        nrv_unit_price IS NULL
        OR (
            nrv_unit_price >= 0
            AND nrv_unit_price < 1000000000000000000
            AND nrv_unit_price = trunc(nrv_unit_price, 6)
        )
    ) NOT VALID;

ALTER TABLE mc_stock_item
    VALIDATE CONSTRAINT chk_mc_stock_item_nrv_unit_price;

-- 4. GAP-W4-SRV-002: mc_order_line_fulfillment Pre-Close Audit Metadata
--    (preclosed_qty, preclose_reason, and due_on_date already exist from V005)
ALTER TABLE mc_order_line_fulfillment
    ADD COLUMN IF NOT EXISTS preclose_date date,
    ADD COLUMN IF NOT EXISTS preclosed_at timestamptz(6),
    ADD COLUMN IF NOT EXISTS preclosed_by uuid;

ALTER TABLE mc_order_line_fulfillment
    DROP CONSTRAINT IF EXISTS fk_mc_order_fulfill_preclosed_by;

ALTER TABLE mc_order_line_fulfillment
    ADD CONSTRAINT fk_mc_order_fulfill_preclosed_by FOREIGN KEY (preclosed_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_order_line_fulfillment
    VALIDATE CONSTRAINT fk_mc_order_fulfill_preclosed_by;
