-- Insurance Brokerage: leads and a simple pipeline. Pipeline stage names are the company's own (kept with the other client labels, kind
-- LEAD_STAGE; nothing pre-filled). A lead is open, won or lost. Winning creates a client from the lead's name and contact details only: no
-- policy, no invoice and no identity number is created or copied.
CREATE TABLE IF NOT EXISTS insbrok_leads (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL,
    name                VARCHAR(200) NOT NULL,
    lead_type           VARCHAR(20)  NOT NULL,
    contact_name        VARCHAR(200),
    contact_email       VARCHAR(200),
    contact_phone       VARCHAR(30),
    source              VARCHAR(40),
    interest            VARCHAR(200),
    expected_premium    NUMERIC(15,2),
    notes               VARCHAR(1000),
    stage_label_id      UUID,
    status              VARCHAR(8) NOT NULL DEFAULT 'OPEN',
    lost_reason         VARCHAR(500),
    owner_user_id       UUID,
    converted_client_id UUID,
    created_by          UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    closed_at           TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_insbrok_leads ON insbrok_leads (tenant_id, status, created_at DESC);
