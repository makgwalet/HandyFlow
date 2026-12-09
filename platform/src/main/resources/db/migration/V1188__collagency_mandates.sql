-- Collections Agency: the creditor client's mandate, with dates, settlement limits and scope.
-- Nothing is enforced unless a mandate is marked enforced; with no mandate the agency behaves exactly as before.
CREATE TABLE IF NOT EXISTS collagency_mandates (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL,
    client_id           UUID NOT NULL,
    start_date          DATE NOT NULL,
    end_date            DATE,
    scope_note          TEXT,
    min_settlement_pct  NUMERIC(5,2),
    max_plan_months     INTEGER,
    enforced            BOOLEAN NOT NULL DEFAULT FALSE,
    document_reference  VARCHAR(255),
    ended_at            TIMESTAMPTZ,
    created_by          UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_collagency_mandate_dates CHECK (end_date IS NULL OR end_date >= start_date),
    CONSTRAINT chk_collagency_mandate_pct CHECK (min_settlement_pct IS NULL OR (min_settlement_pct > 0 AND min_settlement_pct <= 100)),
    CONSTRAINT chk_collagency_mandate_months CHECK (max_plan_months IS NULL OR max_plan_months >= 1)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_collagency_mandate_current ON collagency_mandates (tenant_id, client_id) WHERE ended_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_collagency_mandates_client ON collagency_mandates (tenant_id, client_id);
