-- POS phase 1B-2b. Re-runnable. Swaps the one-open-session-per-tenant index for one that only covers sessions with no till,
-- so several tills can each have an open session when a tenant turns on multi_till. Tenants without tills keep exactly the
-- same protection (every one of their sessions has no till). The per-till index came with V1329.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pos_cash_sessions WHERE status = 'OPEN' AND till_id IS NULL
               GROUP BY tenant_id HAVING COUNT(*) > 1) THEN
        RAISE NOTICE 'pos_cash_sessions: a tenant has more than one OPEN session without a till; indexes left as they are';
    ELSE
        CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_sessions_one_open_no_till
            ON pos_cash_sessions (tenant_id) WHERE status = 'OPEN' AND till_id IS NULL;
        -- Only after the replacement exists, so there is no moment without protection.
        DROP INDEX IF EXISTS uq_pos_sessions_one_open;
    END IF;
END $$;
