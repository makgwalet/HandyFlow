-- Bookkeeping audit B4: who posted a journal, whether it was the person who prepared it and why, and a per-business switch.
ALTER TABLE bk_journal_entries ADD COLUMN IF NOT EXISTS posted_by UUID;
ALTER TABLE bk_journal_entries ADD COLUMN IF NOT EXISTS self_posted BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE bk_journal_entries ADD COLUMN IF NOT EXISTS self_post_reason TEXT;

CREATE TABLE IF NOT EXISTS bk_settings (
    tenant_id          UUID PRIMARY KEY,
    journal_separation VARCHAR(3) NOT NULL DEFAULT 'OFF' CHECK (journal_separation IN ('OFF', 'ON')),
    updated_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
