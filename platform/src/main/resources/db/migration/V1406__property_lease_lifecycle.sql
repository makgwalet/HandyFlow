-- PR-15: governed lease lifecycle.
-- leases.status keeps the values the money code already relies on (ACTIVE, TERMINATED, EXPIRED) and gains the steps before a lease
-- commences (DRAFT, UNDER_REVIEW, PENDING_SIGNATURES, SIGNED, SCHEDULED, CANCELLED). While a lease is ACTIVE, "stage" says whether it is
-- in a side process (NOTICE_GIVEN, RENEWAL_PENDING, TERMINATION_PENDING); billing keeps running because status stays ACTIVE.
ALTER TABLE leases ADD COLUMN IF NOT EXISTS stage VARCHAR(24);

ALTER TABLE property_settings ADD COLUMN IF NOT EXISTS lease_workflow BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS lease_status_history (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL,
    lease_id     UUID         NOT NULL,
    from_status  VARCHAR(24),
    to_status    VARCHAR(24)  NOT NULL,
    reason       TEXT,
    evidence     TEXT,
    actor_id     UUID,
    actor_label  VARCHAR(80)  NOT NULL,        -- the user's role in this move, or SYSTEM
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_lease_status_history_lease ON lease_status_history (tenant_id, lease_id, created_at);

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_lease_stage') THEN
        ALTER TABLE leases ADD CONSTRAINT chk_lease_stage CHECK (stage IS NULL OR stage IN ('NOTICE_GIVEN','RENEWAL_PENDING','TERMINATION_PENDING'));
    END IF;
END $$;
