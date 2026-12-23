-- Insurance Brokerage: a policy's commission can be shared between advisers, as whole percentages that add up to 100.
-- A split only changes who the income report credits (the "by adviser" view). It posts nothing, pays no one and changes no invoice.
-- A policy with no rows here is credited wholly to its client's adviser, as before. Holds no identity numbers.

CREATE TABLE IF NOT EXISTS insbrok_policy_splits (
    id              UUID         PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    policy_id       UUID         NOT NULL REFERENCES insbrok_policies (id),
    adviser_user_id UUID         NOT NULL,
    percent         SMALLINT     NOT NULL CHECK (percent BETWEEN 1 AND 100),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by      UUID,
    UNIQUE (tenant_id, policy_id, adviser_user_id)
);
CREATE INDEX IF NOT EXISTS idx_insbrok_policy_splits_policy ON insbrok_policy_splits (tenant_id, policy_id);
