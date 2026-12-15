-- POS hardening, phase 1A (audit findings F-03 and F-10). Re-runnable. Additive only.

-- F-03: optimistic-lock version on POS stock rows. Existing rows start at 0.
ALTER TABLE pos_stock_items
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- F-10: at most one OPEN cash session per tenant. The older index on (tenant_id, status)
-- was not unique. If a tenant already has two open sessions we do NOT guess which to close:
-- the unique index is skipped with a notice, and the application check still applies.
-- Close the extra session in the screen and run this file again to add the index.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pos_cash_sessions
               WHERE status = 'OPEN'
               GROUP BY tenant_id HAVING COUNT(*) > 1) THEN
        RAISE NOTICE 'pos_cash_sessions: a tenant has more than one OPEN session; unique index uq_pos_sessions_one_open not created';
    ELSE
        CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_sessions_one_open
            ON pos_cash_sessions (tenant_id) WHERE status = 'OPEN';
    END IF;
END $$;
