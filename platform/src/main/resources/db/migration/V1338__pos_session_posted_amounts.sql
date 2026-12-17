-- P2: what POS posted for a shift, so a later difference is shown instead of hidden. Old shifts stay empty (unknown).
ALTER TABLE pos_cash_sessions ADD COLUMN IF NOT EXISTS journal_entry_id UUID;
ALTER TABLE pos_cash_sessions ADD COLUMN IF NOT EXISTS journal_total NUMERIC(15,2);
ALTER TABLE pos_cash_sessions ADD COLUMN IF NOT EXISTS journal_attempts INTEGER NOT NULL DEFAULT 0;
