-- V1175: reversing a posted journal. A reversal is a new posted journal with debits and credits swapped; the two are linked so each can be traced to the other.
-- Nothing is edited or deleted. At most one reversal per journal (a unique index, so two people cannot both reverse it).
ALTER TABLE bk_journal_entries ADD COLUMN IF NOT EXISTS reverses_entry_id    UUID REFERENCES bk_journal_entries(id);
ALTER TABLE bk_journal_entries ADD COLUMN IF NOT EXISTS reversed_by_entry_id UUID REFERENCES bk_journal_entries(id);
ALTER TABLE bk_journal_entries ADD COLUMN IF NOT EXISTS reversal_reason      TEXT;
CREATE UNIQUE INDEX IF NOT EXISTS uq_bk_journal_reverses ON bk_journal_entries (reverses_entry_id) WHERE reverses_entry_id IS NOT NULL;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_bk_journal_not_self_reversed') THEN
        ALTER TABLE bk_journal_entries ADD CONSTRAINT ck_bk_journal_not_self_reversed CHECK (reverses_entry_id IS NULL OR reverses_entry_id <> id);
    END IF;
END $$;
