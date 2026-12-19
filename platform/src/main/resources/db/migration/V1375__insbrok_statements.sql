-- Insurance Brokerage: insurer commission statements, typed in by hand, matched to expected commission by a person.
-- Records only: nothing here posts to accounting. A closed statement is never changed.
CREATE TABLE IF NOT EXISTS insbrok_statements (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    insurer_id     UUID NOT NULL REFERENCES insbrok_insurers (id),
    reference      VARCHAR(60) NOT NULL,
    statement_date DATE NOT NULL,
    period_from    DATE,
    period_to      DATE,
    status         VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
    created_by     UUID,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    closed_at      TIMESTAMPTZ,
    CHECK (period_to IS NULL OR period_from IS NULL OR period_to >= period_from)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_insbrok_statement_ref ON insbrok_statements (tenant_id, insurer_id, lower(reference));

CREATE TABLE IF NOT EXISTS insbrok_statement_lines (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    statement_id  UUID NOT NULL REFERENCES insbrok_statements (id),
    policy_number VARCHAR(60),
    description   VARCHAR(200),
    amount        NUMERIC(15,2) NOT NULL CHECK (amount <> 0),   -- a negative line is a charge back
    expected_id   UUID REFERENCES insbrok_expected_commissions (id),
    matched_by    UUID,
    matched_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_statement_lines_stmt ON insbrok_statement_lines (tenant_id, statement_id);
CREATE INDEX IF NOT EXISTS idx_insbrok_statement_lines_expected ON insbrok_statement_lines (tenant_id, expected_id);
