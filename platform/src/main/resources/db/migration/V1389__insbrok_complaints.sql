-- Insurance Brokerage: a register of client complaints. It records what was received, who is handling it and how it ended. No response-time
-- targets are set or claimed here. A closed complaint is never edited.
CREATE TABLE IF NOT EXISTS insbrok_complaints (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    client_id       UUID NOT NULL,
    received_on     DATE NOT NULL,
    subject         VARCHAR(200) NOT NULL,
    details         VARCHAR(1000),
    status          VARCHAR(13) NOT NULL DEFAULT 'RECEIVED',
    handler_user_id UUID,
    outcome_note    VARCHAR(500),
    resolved_on     DATE,
    closed_on       DATE,
    created_by      UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_complaints ON insbrok_complaints (tenant_id, status, received_on DESC);
CREATE INDEX IF NOT EXISTS idx_insbrok_complaints_client ON insbrok_complaints (tenant_id, client_id);
