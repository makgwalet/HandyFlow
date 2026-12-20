-- V1422__insurance_hardening.sql
-- INS-01..09: data checks, "Scheduled" status, staged reminders, duplicate lookup, audit trail.
-- Checks are NOT VALID so old rows that already break a rule do not block the migration; new and edited rows are checked.

ALTER TABLE ins_policies ADD COLUMN IF NOT EXISTS reminder_stage INTEGER;

ALTER TABLE ins_policies DROP CONSTRAINT IF EXISTS ck_ins_policies_premium;
ALTER TABLE ins_policies ADD CONSTRAINT ck_ins_policies_premium CHECK (premium_amount >= 0) NOT VALID;
ALTER TABLE ins_policies DROP CONSTRAINT IF EXISTS ck_ins_policies_sum;
ALTER TABLE ins_policies ADD CONSTRAINT ck_ins_policies_sum CHECK (sum_insured IS NULL OR sum_insured >= 0) NOT VALID;
ALTER TABLE ins_policies DROP CONSTRAINT IF EXISTS ck_ins_policies_excess;
ALTER TABLE ins_policies ADD CONSTRAINT ck_ins_policies_excess CHECK (excess_amount IS NULL OR excess_amount >= 0) NOT VALID;
ALTER TABLE ins_policies DROP CONSTRAINT IF EXISTS ck_ins_policies_dates;
ALTER TABLE ins_policies ADD CONSTRAINT ck_ins_policies_dates CHECK (expiry_date > start_date) NOT VALID;
ALTER TABLE ins_policies DROP CONSTRAINT IF EXISTS ck_ins_policies_line;
ALTER TABLE ins_policies ADD CONSTRAINT ck_ins_policies_line CHECK (line_of_business IN ('MOTOR','PROPERTY','EQUIPMENT','LIABILITY','OTHER')) NOT VALID;
ALTER TABLE ins_policies DROP CONSTRAINT IF EXISTS ck_ins_policies_freq;
ALTER TABLE ins_policies ADD CONSTRAINT ck_ins_policies_freq CHECK (premium_frequency IN ('MONTHLY','QUARTERLY','ANNUAL')) NOT VALID;
ALTER TABLE ins_policies DROP CONSTRAINT IF EXISTS ck_ins_policies_asset_type;
ALTER TABLE ins_policies ADD CONSTRAINT ck_ins_policies_asset_type CHECK (asset_type IS NULL OR asset_type IN ('VEHICLE','PROPERTY','EQUIPMENT','OTHER')) NOT VALID;
ALTER TABLE ins_policies DROP CONSTRAINT IF EXISTS ck_ins_policies_status;
ALTER TABLE ins_policies ADD CONSTRAINT ck_ins_policies_status CHECK (status IN ('SCHEDULED','ACTIVE','LAPSED','CANCELLED','EXPIRED','RENEWED')) NOT VALID;

-- duplicate lookup (insurer + number, case-insensitive); a warning in the service, not a hard unique rule
CREATE INDEX IF NOT EXISTS idx_ins_policies_dup ON ins_policies (tenant_id, lower(insurer_name), lower(policy_number));
-- the sweeps look at status + dates across all tenants
CREATE INDEX IF NOT EXISTS idx_ins_policies_sweep ON ins_policies (status, expiry_date);

CREATE TABLE IF NOT EXISTS ins_policy_events (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    policy_id   UUID NOT NULL REFERENCES ins_policies (id) ON DELETE CASCADE,
    event_type  VARCHAR(30) NOT NULL,
    summary     VARCHAR(500) NOT NULL,
    old_value   VARCHAR(500),
    new_value   VARCHAR(500),
    actor_id    UUID,
    actor_name  VARCHAR(200),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ins_policy_events_policy ON ins_policy_events (tenant_id, policy_id, created_at DESC);
