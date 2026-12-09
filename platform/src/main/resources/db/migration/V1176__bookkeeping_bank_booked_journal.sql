-- V1176: remember which journal a bank line created when it was categorised, so "undo this categorisation" can reverse exactly that journal and no other.
-- Lines matched to a journal that already existed, and lines categorised before this, have no value here and can only be unmatched. Re-runnable.
ALTER TABLE bk_bank_transactions ADD COLUMN IF NOT EXISTS booked_journal_id UUID REFERENCES bk_journal_entries(id);
