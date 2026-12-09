-- A second person reviewing a signed bank reconciliation. The review is recorded on the reconciliation itself (who, when, any reason).
-- bk_settings.reconciliation_review is OFF by default: when ON, reviewing a reconciliation you signed yourself needs a recorded reason
-- (a one-person practice has no one else), as with posting your own journal. Nothing else changes.
ALTER TABLE bk_reconciliations ADD COLUMN IF NOT EXISTS reviewed_by UUID;
ALTER TABLE bk_reconciliations ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMPTZ;
ALTER TABLE bk_reconciliations ADD COLUMN IF NOT EXISTS review_note TEXT;
ALTER TABLE bk_settings ADD COLUMN IF NOT EXISTS reconciliation_review VARCHAR(3) NOT NULL DEFAULT 'OFF';
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'bk_settings_recon_review_chk') THEN
        ALTER TABLE bk_settings ADD CONSTRAINT bk_settings_recon_review_chk CHECK (reconciliation_review IN ('ON', 'OFF'));
    END IF;
END $$;
