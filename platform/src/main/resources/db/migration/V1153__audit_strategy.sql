-- V1153: a multi-year audit strategy and which areas it intends to cover in which year (gap G12).
-- Annual plans are not changed. A strategy is a statement of intent that the annual plans are checked against. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_strategies (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL,
    name        VARCHAR(200) NOT NULL,
    start_year  INTEGER      NOT NULL CHECK (start_year BETWEEN 2000 AND 2200),
    end_year    INTEGER      NOT NULL CHECK (end_year BETWEEN 2000 AND 2200),
    objectives  VARCHAR(2000),
    status      VARCHAR(10)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED')),
    approved_by UUID,
    approved_at TIMESTAMPTZ,
    created_by  UUID,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_audit_strategy_years CHECK (end_year >= start_year AND end_year - start_year < 5)
);
CREATE INDEX IF NOT EXISTS idx_audit_strategies_tenant ON audit_strategies (tenant_id, start_year DESC);
CREATE TABLE IF NOT EXISTS audit_strategy_coverage (
    strategy_id       UUID         NOT NULL REFERENCES audit_strategies (id),
    universe_entry_id UUID         NOT NULL REFERENCES audit_universe_entries (id),
    plan_year         INTEGER      NOT NULL,
    tenant_id         UUID         NOT NULL,
    rationale         VARCHAR(300),
    PRIMARY KEY (strategy_id, universe_entry_id, plan_year)
);
