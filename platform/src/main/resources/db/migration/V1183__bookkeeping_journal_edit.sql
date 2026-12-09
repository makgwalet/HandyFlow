-- Editing a draft journal in place. Who last edited it and when are kept on the journal, so that someone who edited another person's draft
-- counts as a preparer for the separate-posting rule (0481) and cannot post it without a reason when that setting is on.
ALTER TABLE bk_journal_entries ADD COLUMN IF NOT EXISTS last_edited_by UUID;
ALTER TABLE bk_journal_entries ADD COLUMN IF NOT EXISTS last_edited_at TIMESTAMPTZ;
