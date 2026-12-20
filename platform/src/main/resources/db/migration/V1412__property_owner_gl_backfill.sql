-- Back-filling owner statement journals (PR-23).
-- A run lists the statements that were issued (or paid) before posting was switched on and have no journal yet.
-- Nothing is posted by the dry run. A different person confirms a date range, and only then can the run be executed.
CREATE TABLE IF NOT EXISTS property_owner_gl_backfill_runs (
    id             UUID PRIMARY KEY,
    tenant_id      UUID         NOT NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'DRY_RUN' CHECK (status IN ('DRY_RUN', 'RANGE_CONFIRMED', 'EXECUTED', 'SUPERSEDED')),
    items          INT          NOT NULL DEFAULT 0,
    blocked        INT          NOT NULL DEFAULT 0,
    earliest       DATE,
    latest         DATE,
    confirmed_from DATE,
    confirmed_to   DATE,
    confirmed_by   UUID,
    confirmed_at   TIMESTAMPTZ,
    confirm_note   VARCHAR(500),
    posted         INT,
    failed         INT,
    executed_by    UUID,
    executed_at    TIMESTAMPTZ,
    created_by     UUID,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS property_owner_gl_backfill_items (
    id             UUID PRIMARY KEY,
    run_id         UUID         NOT NULL REFERENCES property_owner_gl_backfill_runs(id),
    tenant_id      UUID         NOT NULL,
    statement_id   UUID         NOT NULL REFERENCES property_owner_statements(id),
    event          VARCHAR(8)   NOT NULL CHECK (event IN ('ISSUE', 'PAID')),
    journal_date   DATE         NOT NULL,
    owner_name     VARCHAR(200),
    number         VARCHAR(30),
    amount         NUMERIC(14,2) NOT NULL,
    problem        VARCHAR(300),
    outcome        VARCHAR(10)  CHECK (outcome IN ('POSTED', 'FAILED', 'SKIPPED')),
    UNIQUE (run_id, statement_id, event)
);
CREATE INDEX IF NOT EXISTS idx_owner_backfill_items_run ON property_owner_gl_backfill_items (run_id, journal_date);
