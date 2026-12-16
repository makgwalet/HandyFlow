-- POS phase 1B-4a. Re-runnable. Records, per cash session, what happened the last time POS tried to post its sales journal.
-- Old sessions keep NULL ("unknown"); nothing is guessed for them.
ALTER TABLE pos_cash_sessions ADD COLUMN IF NOT EXISTS journal_status       VARCHAR(10);
ALTER TABLE pos_cash_sessions ADD COLUMN IF NOT EXISTS journal_error        VARCHAR(500);
ALTER TABLE pos_cash_sessions ADD COLUMN IF NOT EXISTS journal_attempted_at TIMESTAMPTZ;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pos_sessions_journal_status') THEN
        ALTER TABLE pos_cash_sessions ADD CONSTRAINT ck_pos_sessions_journal_status
            CHECK (journal_status IS NULL OR journal_status IN ('NOT_DUE', 'POSTED', 'SKIPPED', 'FAILED'));
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS ix_pos_sessions_journal_failed ON pos_cash_sessions (tenant_id) WHERE journal_status = 'FAILED';
