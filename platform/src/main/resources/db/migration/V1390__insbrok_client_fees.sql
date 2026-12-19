-- Insurance Brokerage: a record of fees the brokerage charges clients. Record only: no invoice is raised, nothing is posted to the ledger and
-- commission is untouched. Fee type names are the company's own (kept with the other labels, kind FEE_TYPE; nothing pre-filled) and no price is
-- supplied by the system. A paid or waived fee is never edited.
CREATE TABLE IF NOT EXISTS insbrok_client_fees (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    client_id      UUID NOT NULL,
    policy_id      UUID,
    fee_type_id    UUID NOT NULL,
    fee_type_name  VARCHAR(60) NOT NULL,
    amount         NUMERIC(15,2) NOT NULL CHECK (amount > 0),
    charged_on     DATE NOT NULL,
    reference      VARCHAR(60),
    note           VARCHAR(500),
    status         VARCHAR(8) NOT NULL DEFAULT 'CHARGED',
    paid_on        DATE,
    waive_reason   VARCHAR(500),
    created_by     UUID,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_client_fees ON insbrok_client_fees (tenant_id, status, charged_on DESC);
CREATE INDEX IF NOT EXISTS idx_insbrok_client_fees_client ON insbrok_client_fees (tenant_id, client_id);
