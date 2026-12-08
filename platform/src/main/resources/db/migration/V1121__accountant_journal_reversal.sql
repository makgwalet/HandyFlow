-- A reversal journal points at the journal it undoes. One reversal per journal (a second one would double the undo).
ALTER TABLE prac_journals ADD COLUMN IF NOT EXISTS reverses_journal_id UUID REFERENCES prac_journals (id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_prac_journals_reverses ON prac_journals (reverses_journal_id) WHERE reverses_journal_id IS NOT NULL;

-- ACCT-26: reminders to clients about overdue fee notes. Off until the practice switches them on.
ALTER TABLE acc_billing_settings ADD COLUMN IF NOT EXISTS payment_reminders BOOLEAN NOT NULL DEFAULT false;
CREATE TABLE IF NOT EXISTS acc_fee_note_reminders (
    fee_note_id UUID NOT NULL REFERENCES acc_fee_notes (id) ON DELETE CASCADE,
    tenant_id   UUID NOT NULL,
    stage       INTEGER NOT NULL CHECK (stage IN (7, 30, 60)),
    sent_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (fee_note_id, stage)
);
