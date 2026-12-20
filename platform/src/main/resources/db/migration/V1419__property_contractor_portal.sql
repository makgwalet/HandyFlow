-- Contractor portal: a private link per job, and the contractor's own completion claim (PR-30).
ALTER TABLE maintenance_jobs ADD COLUMN IF NOT EXISTS portal_token_hash VARCHAR(64);
ALTER TABLE maintenance_jobs ADD COLUMN IF NOT EXISTS portal_expires_at TIMESTAMPTZ;
ALTER TABLE maintenance_jobs ADD COLUMN IF NOT EXISTS claim_excl NUMERIC(14,2) CHECK (claim_excl IS NULL OR claim_excl > 0);
ALTER TABLE maintenance_jobs ADD COLUMN IF NOT EXISTS claim_vat NUMERIC(14,2) CHECK (claim_vat IS NULL OR claim_vat >= 0);
ALTER TABLE maintenance_jobs ADD COLUMN IF NOT EXISTS claim_invoice_ref VARCHAR(60);
ALTER TABLE maintenance_jobs ADD COLUMN IF NOT EXISTS claim_note VARCHAR(500);
ALTER TABLE maintenance_jobs ADD COLUMN IF NOT EXISTS claimed_at TIMESTAMPTZ;
ALTER TABLE maintenance_jobs ADD COLUMN IF NOT EXISTS decline_reason VARCHAR(300);
CREATE UNIQUE INDEX IF NOT EXISTS uq_maint_jobs_portal_token ON maintenance_jobs (portal_token_hash) WHERE portal_token_hash IS NOT NULL;

-- What the contractor did through the link, for the record.
CREATE TABLE IF NOT EXISTS maintenance_job_portal_events (
    id         UUID PRIMARY KEY,
    tenant_id  UUID         NOT NULL,
    job_id     UUID         NOT NULL REFERENCES maintenance_jobs(id),
    action     VARCHAR(12)  NOT NULL CHECK (action IN ('INVITED', 'OPENED', 'QUOTED', 'DECLINED', 'CLAIMED')),
    ip         VARCHAR(60),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_job_portal_events ON maintenance_job_portal_events (job_id, created_at);
