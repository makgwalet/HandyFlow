-- Collections Agency: optional two-person remittance. Off by default, so existing behaviour is unchanged.
CREATE TABLE IF NOT EXISTS collagency_trust_settings (
    tenant_id                   UUID PRIMARY KEY,
    require_remittance_approval BOOLEAN NOT NULL DEFAULT FALSE,
    allow_self_approval         BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS collagency_remittance_requests (
    id                      UUID PRIMARY KEY,
    tenant_id               UUID NOT NULL,
    client_id               UUID NOT NULL REFERENCES collagency_clients (id),
    status                  VARCHAR(12) NOT NULL DEFAULT 'PENDING',
    expected_amount         NUMERIC(15,2) NOT NULL,
    remittance_date         DATE NOT NULL,
    commission_rate_override NUMERIC(5,2),
    requested_by            UUID,
    requested_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by              UUID,
    decided_at              TIMESTAMPTZ,
    decision_note           TEXT,
    payment_reference       VARCHAR(100),
    transaction_id          UUID,
    CONSTRAINT chk_collagency_remit_req_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'))
);

CREATE INDEX IF NOT EXISTS idx_collagency_remit_req_client ON collagency_remittance_requests (tenant_id, client_id, status);

-- Only one open request per client at a time.
CREATE UNIQUE INDEX IF NOT EXISTS uq_collagency_remit_req_one_pending
    ON collagency_remittance_requests (tenant_id, client_id) WHERE status = 'PENDING';
