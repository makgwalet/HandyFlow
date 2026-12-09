-- V1177: each client's financial year end (the month the year ends), used by the year-end checklist and closing journal. Nothing is assumed: a client with no row has not set one.
CREATE TABLE IF NOT EXISTS bk_client_year_ends (
    client_id      UUID PRIMARY KEY REFERENCES bk_clients(id),
    tenant_id      UUID NOT NULL,
    year_end_month INT  NOT NULL CHECK (year_end_month BETWEEN 1 AND 12),
    updated_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_bk_client_year_ends_tenant ON bk_client_year_ends (tenant_id);
-- One closing journal per client per year, even if two people press the button at once.
CREATE UNIQUE INDEX IF NOT EXISTS uq_bk_year_end_close ON bk_journal_entries (client_id, reference) WHERE reference LIKE 'YEAR END CLOSE%' AND deleted_at IS NULL;
