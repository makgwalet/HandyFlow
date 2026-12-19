-- Insurance Brokerage: an append-only record of who changed what (audit BRK-13). Rows are only ever added.
-- Summaries carry no client identity numbers or contact details: money, dates and field names only.
CREATE TABLE IF NOT EXISTS insbrok_history (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    entity_type VARCHAR(30) NOT NULL,
    entity_id   UUID NOT NULL,
    action      VARCHAR(40) NOT NULL,
    summary     VARCHAR(500) NOT NULL,
    actor_id    UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_history_entity ON insbrok_history (tenant_id, entity_type, entity_id, created_at);
CREATE INDEX IF NOT EXISTS idx_insbrok_history_recent ON insbrok_history (tenant_id, created_at DESC);
