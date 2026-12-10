-- Audit Practice: remember to whom a confirmation link was emailed. Re-runnable.
ALTER TABLE ap_confirmation_links ADD COLUMN IF NOT EXISTS emailed_to VARCHAR(254);
ALTER TABLE ap_confirmation_links ADD COLUMN IF NOT EXISTS emailed_at TIMESTAMPTZ;
