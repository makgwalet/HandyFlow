-- Bookkeeping audit B6, B7: every close and reopen of a client's month is kept, with who, why and what was open.
CREATE TABLE IF NOT EXISTS bk_period_events (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    client_id       UUID NOT NULL REFERENCES bk_clients(id),
    period_id       UUID NOT NULL REFERENCES bk_periods(id),
    event           VARCHAR(10) NOT NULL CHECK (event IN ('CLOSED', 'REOPENED')),
    note            TEXT,
    unreconciled    INT NOT NULL DEFAULT 0,
    drafts          INT NOT NULL DEFAULT 0,
    done_by         UUID,
    done_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_bk_period_events_period ON bk_period_events (period_id, done_at DESC);
CREATE INDEX IF NOT EXISTS idx_bk_period_events_tenant ON bk_period_events (tenant_id, client_id);
