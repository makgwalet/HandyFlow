-- Tenant requests from the portal: "please renew my lease" and "I want to end my lease" (PR-19).
-- A request does not change the lease. Staff read it, answer it, and then use the normal Renew / Terminate steps.
CREATE TABLE IF NOT EXISTS lease_requests (
    id             UUID PRIMARY KEY,
    tenant_id      UUID         NOT NULL,
    lease_id       UUID         NOT NULL REFERENCES leases(id),
    kind           VARCHAR(12)  NOT NULL CHECK (kind IN ('RENEWAL', 'TERMINATION')),
    wanted_date    DATE         NOT NULL,          -- renewal: the new end date; termination: the last day they want to stay
    note           VARCHAR(1000),
    status         VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'WITHDRAWN')),
    requested_by   UUID,                           -- portal user
    requested_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_by     UUID,
    decided_at     TIMESTAMPTZ,
    decision_note  VARCHAR(1000)
);
CREATE INDEX IF NOT EXISTS idx_lease_requests_lease  ON lease_requests (lease_id, requested_at DESC);
CREATE INDEX IF NOT EXISTS idx_lease_requests_tenant ON lease_requests (tenant_id, status, requested_at DESC);
-- One open request of each kind per lease.
CREATE UNIQUE INDEX IF NOT EXISTS uq_lease_requests_open ON lease_requests (lease_id, kind) WHERE status = 'PENDING';
