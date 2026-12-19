-- Insurance Brokerage: clawbacks. When a policy is cancelled the insurer may take commission back; staff enter the amount from the
-- insurer's own terms. A record only, nothing posts to accounting. A clawback is withdrawn, never deleted or edited.
CREATE TABLE IF NOT EXISTS insbrok_clawbacks (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL,
    expected_id  UUID NOT NULL REFERENCES insbrok_expected_commissions (id),
    amount       NUMERIC(15,2) NOT NULL CHECK (amount > 0),
    reason       VARCHAR(200) NOT NULL,
    status       VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'WITHDRAWN')),
    created_by   UUID,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    withdrawn_by UUID,
    withdrawn_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_insbrok_clawbacks_expected ON insbrok_clawbacks (tenant_id, expected_id, status);
