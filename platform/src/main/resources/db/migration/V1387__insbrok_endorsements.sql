-- Insurance Brokerage: endorsements (mid-term changes to a policy) kept as a record. Recording or moving one changes nothing on the policy,
-- raises no invoice and posts nothing: staff update the policy separately. A confirmed or declined endorsement is never edited.
CREATE TABLE IF NOT EXISTS insbrok_endorsements (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    policy_id         UUID NOT NULL,
    client_id         UUID NOT NULL,
    endorsement_type  VARCHAR(20) NOT NULL,
    effective_date    DATE NOT NULL,
    description       VARCHAR(1000) NOT NULL,
    premium_change    NUMERIC(15,2),
    status            VARCHAR(10) NOT NULL DEFAULT 'REQUESTED',
    insurer_reference VARCHAR(60),
    decline_reason    VARCHAR(500),
    created_by        UUID,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_endorsements ON insbrok_endorsements (tenant_id, status, effective_date);
CREATE INDEX IF NOT EXISTS idx_insbrok_endorsements_policy ON insbrok_endorsements (tenant_id, policy_id);
