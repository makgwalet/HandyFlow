-- Insurance Brokerage: insurer commission agreements, expected commission, and an optional client invoice.
-- Nothing here posts to the ledger. Existing behaviour is kept: client_invoice_on_activation defaults to true.
CREATE TABLE IF NOT EXISTS insbrok_commission_agreements (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    insurer_id       UUID NOT NULL REFERENCES insbrok_insurers (id),
    line_of_business VARCHAR(30),                       -- NULL means every line of business
    rate_pct         NUMERIC(5,2) NOT NULL CHECK (rate_pct >= 0 AND rate_pct <= 100),
    effective_from   DATE NOT NULL,
    effective_to     DATE,
    active           BOOLEAN NOT NULL DEFAULT true,
    notes            VARCHAR(500),
    created_by       UUID,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (effective_to IS NULL OR effective_to >= effective_from)
);
CREATE INDEX IF NOT EXISTS idx_insbrok_agreements_lookup ON insbrok_commission_agreements (tenant_id, insurer_id, active);

CREATE TABLE IF NOT EXISTS insbrok_expected_commissions (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    policy_id     UUID NOT NULL REFERENCES insbrok_policies (id),
    insurer_id    UUID NOT NULL,
    term_start    DATE,
    term_end      DATE,
    premium       NUMERIC(15,2) NOT NULL DEFAULT 0,
    rate_pct      NUMERIC(5,2) NOT NULL,
    rate_source   VARCHAR(20) NOT NULL CHECK (rate_source IN ('POLICY', 'AGREEMENT', 'CLIENT_DEFAULT')),
    amount        NUMERIC(15,2) NOT NULL,
    status        VARCHAR(20) NOT NULL DEFAULT 'EXPECTED' CHECK (status IN ('EXPECTED', 'VOID')),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, policy_id)
);
CREATE INDEX IF NOT EXISTS idx_insbrok_expected_insurer ON insbrok_expected_commissions (tenant_id, insurer_id, status);

ALTER TABLE insbrok_settings ADD COLUMN IF NOT EXISTS client_invoice_on_activation BOOLEAN NOT NULL DEFAULT true;
