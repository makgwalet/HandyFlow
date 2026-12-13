-- Richer site diary: hours lost and why (for extension-of-time claims), labour by trade, deliveries, instructions received.
ALTER TABLE site_diaries ADD COLUMN IF NOT EXISTS lost_hours      NUMERIC(4,1);
ALTER TABLE site_diaries ADD COLUMN IF NOT EXISTS delay_cause     VARCHAR(20);
ALTER TABLE site_diaries ADD COLUMN IF NOT EXISTS labour_by_trade TEXT;
ALTER TABLE site_diaries ADD COLUMN IF NOT EXISTS deliveries      TEXT;
ALTER TABLE site_diaries ADD COLUMN IF NOT EXISTS instructions    TEXT;
