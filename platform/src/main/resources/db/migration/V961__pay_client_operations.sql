-- Operations: who looks after each client, the service level promised, and whether onboarding is finished.
-- One consultant and one reviewer per client (they must be different people - enforced in the service and here).
-- SLA cut-offs are days BEFORE the pay date; null = no target set. activated_at null = still onboarding.
ALTER TABLE pay_clients
    ADD COLUMN IF NOT EXISTS consultant_user_id UUID,
    ADD COLUMN IF NOT EXISTS consultant_name    VARCHAR(200),
    ADD COLUMN IF NOT EXISTS reviewer_user_id   UUID,
    ADD COLUMN IF NOT EXISTS reviewer_name      VARCHAR(200),
    ADD COLUMN IF NOT EXISTS service_package    VARCHAR(60),
    ADD COLUMN IF NOT EXISTS sla_inputs_days    INTEGER,
    ADD COLUMN IF NOT EXISTS sla_review_days    INTEGER,
    ADD COLUMN IF NOT EXISTS sla_approval_days  INTEGER,
    ADD COLUMN IF NOT EXISTS activated_at       TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS activated_by       UUID,
    ADD COLUMN IF NOT EXISTS onboarding_note    VARCHAR(500);

-- Clients that already exist were already being served: treat them as activated.
UPDATE pay_clients SET activated_at = created_at WHERE activated_at IS NULL;

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pay_clients_consultant_not_reviewer') THEN
        ALTER TABLE pay_clients ADD CONSTRAINT ck_pay_clients_consultant_not_reviewer
            CHECK (consultant_user_id IS NULL OR reviewer_user_id IS NULL OR consultant_user_id <> reviewer_user_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pay_clients_sla_days') THEN
        ALTER TABLE pay_clients ADD CONSTRAINT ck_pay_clients_sla_days CHECK (
            (sla_inputs_days IS NULL OR sla_inputs_days BETWEEN 0 AND 60) AND
            (sla_review_days IS NULL OR sla_review_days BETWEEN 0 AND 60) AND
            (sla_approval_days IS NULL OR sla_approval_days BETWEEN 0 AND 60));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_pay_clients_consultant ON pay_clients (tenant_id, consultant_user_id);
