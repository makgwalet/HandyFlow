-- Insurance Brokerage: a client onboarding checklist. The company lists the items it asks for per client type (nothing is pre-filled), a
-- checklist is copied onto a client when onboarding starts, and a decision is kept as an append-only record. The system holds evidence
-- references and decisions; it does not certify that any legal requirement is met.
CREATE TABLE IF NOT EXISTS insbrok_onboarding_templates (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    client_type VARCHAR(20)  NOT NULL,
    item_name   VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    required    BOOLEAN NOT NULL DEFAULT TRUE,
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_onb_templates ON insbrok_onboarding_templates (tenant_id, client_type, active);

CREATE TABLE IF NOT EXISTS insbrok_client_onboarding (
    client_id  UUID PRIMARY KEY,
    tenant_id  UUID NOT NULL,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_by UUID
);

CREATE TABLE IF NOT EXISTS insbrok_onboarding_items (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL,
    client_id          UUID NOT NULL,
    item_name          VARCHAR(120) NOT NULL,
    required           BOOLEAN NOT NULL DEFAULT TRUE,
    status             VARCHAR(12) NOT NULL DEFAULT 'REQUESTED',
    evidence_reference VARCHAR(200),
    waive_reason       VARCHAR(500),
    received_on        DATE,
    verified_on        DATE,
    verified_by        UUID,
    updated_by         UUID,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_onb_items_client ON insbrok_onboarding_items (tenant_id, client_id);

-- Decisions are only ever added. The current state of a client's onboarding is its latest decision.
CREATE TABLE IF NOT EXISTS insbrok_onboarding_decisions (
    id         UUID PRIMARY KEY,
    tenant_id  UUID NOT NULL,
    client_id  UUID NOT NULL,
    decision   VARCHAR(12) NOT NULL,
    note       VARCHAR(1000),
    decided_by UUID,
    decided_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_onb_decisions ON insbrok_onboarding_decisions (tenant_id, client_id, decided_at);
