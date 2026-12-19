-- Insurance Brokerage: a log of claims the brokerage helps clients with. The brokerage does not decide claims; this records what was reported,
-- what the insurer said and when. Amounts are notes only: no ledger entry, no payment and no effect on commission. A closed claim is never edited.
CREATE TABLE IF NOT EXISTS insbrok_claims (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    policy_id         UUID NOT NULL,
    client_id         UUID NOT NULL,
    incident_date     DATE NOT NULL,
    reported_on       DATE NOT NULL DEFAULT CURRENT_DATE,
    description       VARCHAR(1000) NOT NULL,
    amount_claimed    NUMERIC(15,2),
    amount_settled    NUMERIC(15,2),
    status            VARCHAR(10) NOT NULL DEFAULT 'REPORTED',
    insurer_reference VARCHAR(60),
    outcome_note      VARCHAR(500),
    created_by        UUID,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_claims ON insbrok_claims (tenant_id, status, reported_on DESC);
CREATE INDEX IF NOT EXISTS idx_insbrok_claims_policy ON insbrok_claims (tenant_id, policy_id);
