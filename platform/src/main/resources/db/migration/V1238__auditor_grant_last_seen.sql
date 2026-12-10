-- When an invited auditor last opened a business in the auditor portal, so the business can see whether an invite is being used.
-- Written at most every ten minutes per grant. Re-runnable.
ALTER TABLE auditor_access_grants ADD COLUMN IF NOT EXISTS last_seen_at TIMESTAMPTZ;
