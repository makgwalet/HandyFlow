-- Building operating-cost pool and year-end recovery reconciliation for commercial leases (PR-29).
CREATE TABLE IF NOT EXISTS property_cost_pool (
    id          UUID PRIMARY KEY,
    tenant_id   UUID          NOT NULL,
    property_id UUID          NOT NULL,
    year        INT           NOT NULL CHECK (year BETWEEN 2000 AND 2100),
    category    VARCHAR(60)   NOT NULL,
    amount      NUMERIC(14,2) NOT NULL CHECK (amount >= 0),
    recoverable BOOLEAN       NOT NULL DEFAULT TRUE,
    note        VARCHAR(300),
    created_by  UUID,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (property_id, year, category)
);

CREATE TABLE IF NOT EXISTS property_recovery_runs (
    id          UUID PRIMARY KEY,
    tenant_id   UUID          NOT NULL,
    property_id UUID          NOT NULL,
    year        INT           NOT NULL,
    basis       VARCHAR(14)   NOT NULL CHECK (basis IN ('AREA', 'LEASE_PERCENT')),
    cap_percent NUMERIC(6,2)  CHECK (cap_percent IS NULL OR cap_percent >= 0),   -- most a shortfall may be, as % of the estimates billed
    pool_total  NUMERIC(14,2) NOT NULL,
    status      VARCHAR(8)    NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'POSTED')),
    created_by  UUID,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    posted_by   UUID,
    posted_at   TIMESTAMPTZ,
    UNIQUE (property_id, year)
);

CREATE TABLE IF NOT EXISTS property_recovery_lines (
    id            UUID PRIMARY KEY,
    tenant_id     UUID          NOT NULL,
    run_id        UUID          NOT NULL REFERENCES property_recovery_runs(id),
    lease_id      UUID          NOT NULL,
    lessee        VARCHAR(200),
    unit          VARCHAR(120),
    share_percent NUMERIC(8,4)  NOT NULL,
    share_amount  NUMERIC(14,2) NOT NULL,
    billed        NUMERIC(14,2) NOT NULL,
    true_up       NUMERIC(14,2) NOT NULL,        -- share less billed; negative means the tenant paid too much
    charge        NUMERIC(14,2) NOT NULL,        -- what will be charged: true-up held to the cap, never negative
    outcome       VARCHAR(12)   NOT NULL CHECK (outcome IN ('CHARGE', 'REFUND_DUE', 'NIL', 'SKIPPED', 'POSTED')),
    problem       VARCHAR(200),
    UNIQUE (run_id, lease_id)
);
