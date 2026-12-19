-- Insurance Brokerage: a renewals work list. How far ahead a policy appears is a per-company setting (default 90 days). An outcome is
-- recorded once per policy per expiry date and only ever added. Recording an outcome changes no policy and raises no invoice.
ALTER TABLE insbrok_settings ADD COLUMN IF NOT EXISTS renewal_lookahead_days INTEGER NOT NULL DEFAULT 90;

CREATE TABLE IF NOT EXISTS insbrok_renewal_outcomes (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    policy_id   UUID NOT NULL,
    expiry_date DATE NOT NULL,
    outcome     VARCHAR(12) NOT NULL,
    note        VARCHAR(500),
    recorded_by UUID,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (policy_id, expiry_date)
);
CREATE INDEX IF NOT EXISTS idx_insbrok_renewal_outcomes ON insbrok_renewal_outcomes (tenant_id, policy_id);
