-- Property PR-7: tenant portal acknowledgement of notices, and maintenance requests.
ALTER TABLE lease_notices ADD COLUMN IF NOT EXISTS acknowledged_at TIMESTAMP;

CREATE TABLE IF NOT EXISTS maintenance_requests (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID          NOT NULL,
    lease_id     UUID          NOT NULL REFERENCES leases(id),
    unit_id      UUID,
    title        VARCHAR(120)  NOT NULL,
    description  VARCHAR(2000),
    category     VARCHAR(20)   NOT NULL DEFAULT 'OTHER',    -- PLUMBING, ELECTRICAL, SECURITY, APPLIANCE, STRUCTURE, OTHER
    urgent       BOOLEAN       NOT NULL DEFAULT FALSE,
    status       VARCHAR(12)   NOT NULL DEFAULT 'OPEN',     -- OPEN, IN_PROGRESS, DONE, CANCELLED
    staff_note   VARCHAR(1000),
    reported_by  UUID,                                      -- the portal user
    created_at   TIMESTAMP     NOT NULL DEFAULT now(),
    updated_at   TIMESTAMP     NOT NULL DEFAULT now(),
    resolved_at  TIMESTAMP,
    CONSTRAINT chk_maint_status CHECK (status IN ('OPEN','IN_PROGRESS','DONE','CANCELLED'))
);
CREATE INDEX IF NOT EXISTS ix_maint_tenant_status ON maintenance_requests (tenant_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_maint_lease ON maintenance_requests (lease_id, created_at DESC);
