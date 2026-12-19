-- Insurance Brokerage: client stages and segments, and a log of staff-typed contact notes. The company defines its own stage and segment
-- names (nothing is pre-filled). The contact log holds a short note only: no message bodies, no attachments, no identity numbers.
CREATE TABLE IF NOT EXISTS insbrok_client_labels (
    id         UUID PRIMARY KEY,
    tenant_id  UUID NOT NULL,
    kind       VARCHAR(10) NOT NULL,
    name       VARCHAR(60) NOT NULL,
    active     BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_labels ON insbrok_client_labels (tenant_id, kind, active);

ALTER TABLE insbrok_clients ADD COLUMN IF NOT EXISTS stage_label_id UUID;

CREATE TABLE IF NOT EXISTS insbrok_client_segments (
    client_id UUID NOT NULL,
    label_id  UUID NOT NULL,
    tenant_id UUID NOT NULL,
    added_by  UUID,
    added_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (client_id, label_id)
);

CREATE TABLE IF NOT EXISTS insbrok_client_comms (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    client_id      UUID NOT NULL,
    occurred_on    DATE NOT NULL,
    channel        VARCHAR(12) NOT NULL,
    summary        VARCHAR(1000) NOT NULL,
    follow_up_on   DATE,
    follow_up_done BOOLEAN NOT NULL DEFAULT FALSE,
    created_by     UUID,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_comms ON insbrok_client_comms (tenant_id, client_id, occurred_on DESC);
