-- V1199: Collections Agency strategies. A strategy picks open accounts by balance and days since placement and lists steps by days since placement.
-- A step is SUGGESTED to a collector; nothing is sent, raised or changed automatically. None are shipped: an administrator writes them.
CREATE TABLE IF NOT EXISTS collagency_strategies (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(300),
    priority    INTEGER NOT NULL CHECK (priority BETWEEN 1 AND 999),
    min_balance NUMERIC(15,2) CHECK (min_balance IS NULL OR min_balance >= 0),
    max_balance NUMERIC(15,2),
    min_days    INTEGER CHECK (min_days IS NULL OR min_days >= 0),
    max_days    INTEGER,
    quiet_days  INTEGER NOT NULL DEFAULT 3 CHECK (quiet_days BETWEEN 0 AND 30),
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_collagency_strategies_tenant ON collagency_strategies (tenant_id, active);

CREATE TABLE IF NOT EXISTS collagency_strategy_steps (
    id          UUID PRIMARY KEY,
    strategy_id UUID NOT NULL REFERENCES collagency_strategies (id) ON DELETE CASCADE,
    tenant_id   UUID NOT NULL,
    after_days  INTEGER NOT NULL CHECK (after_days BETWEEN 0 AND 730),
    action      VARCHAR(25) NOT NULL CHECK (action IN ('CALL', 'SEND_REMINDER', 'SEND_DEMAND', 'ESCALATE_TO_CLIENT', 'REVIEW_RETURN', 'OTHER')),
    instruction VARCHAR(300),
    UNIQUE (strategy_id, after_days)
);

-- A step done (or passed over because a later one fell due first) on one account. Once per account and step.
CREATE TABLE IF NOT EXISTS collagency_strategy_done (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    debtor_account_id UUID NOT NULL,
    strategy_id       UUID NOT NULL,
    step_id           UUID NOT NULL,
    outcome           VARCHAR(12) NOT NULL CHECK (outcome IN ('DONE', 'SKIPPED_LATE')),
    done_by           UUID,
    done_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (debtor_account_id, step_id)
);
CREATE INDEX IF NOT EXISTS idx_collagency_strategy_done_account ON collagency_strategy_done (tenant_id, debtor_account_id);
