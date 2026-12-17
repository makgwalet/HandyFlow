-- P5: allow a PENDING journal status ("the close saved, the post not yet recorded"). Safe to run twice.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pos_sessions_journal_status') THEN
        ALTER TABLE pos_cash_sessions DROP CONSTRAINT ck_pos_sessions_journal_status;
    END IF;
    ALTER TABLE pos_cash_sessions ADD CONSTRAINT ck_pos_sessions_journal_status
        CHECK (journal_status IS NULL OR journal_status IN ('PENDING', 'NOT_DUE', 'POSTED', 'SKIPPED', 'FAILED'));
END $$;
