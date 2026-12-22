-- HR audit 2.6: parental leave shared between two parents.
--
-- HR sets a pool of days for one family (the number is HR's, from the company's own rule or agreement: nothing is built in) and gives each of up to two
-- employees a share. A share is only put on a person's PARENTAL leave balance when HR presses "Put on balance"; the ledger then takes an ordinary dated
-- adjustment, so nothing about leave balances changes until then. The label must not hold a child's name or any ID number. Every step is kept with who and why.

CREATE TABLE IF NOT EXISTS hr_parental_pools (
    id          UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID          NOT NULL REFERENCES tenants(id),
    label       VARCHAR(80)   NOT NULL CHECK (length(btrim(label)) > 0),
    total_days  NUMERIC(5,2)  NOT NULL CHECK (total_days > 0 AND total_days <= 365),
    status      VARCHAR(10)   NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','CLOSED')),
    created_by  UUID,
    created_at  TIMESTAMP     NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_parental_pools_tenant ON hr_parental_pools (tenant_id, status);

CREATE TABLE IF NOT EXISTS hr_parental_pool_members (
    pool_id         UUID          NOT NULL REFERENCES hr_parental_pools(id),
    tenant_id       UUID          NOT NULL REFERENCES tenants(id),
    employee_id     UUID          NOT NULL,
    allocated_days  NUMERIC(5,2)  NOT NULL CHECK (allocated_days >= 0 AND allocated_days <= 365),
    applied_days    NUMERIC(5,2)  NOT NULL DEFAULT 0 CHECK (applied_days >= 0 AND applied_days <= allocated_days),
    PRIMARY KEY (pool_id, employee_id)
);
CREATE INDEX IF NOT EXISTS idx_hr_parental_pool_members_employee ON hr_parental_pool_members (tenant_id, employee_id);

CREATE TABLE IF NOT EXISTS hr_parental_pool_history (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants(id),
    pool_id     UUID         NOT NULL,
    employee_id UUID,
    action      VARCHAR(20)  NOT NULL CHECK (action IN ('CREATED','TOTAL','ALLOCATED','APPLIED','CLOSED')),
    detail      TEXT         NOT NULL,
    reason      TEXT         NOT NULL CHECK (length(btrim(reason)) >= 5),
    changed_by  UUID,
    changed_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_parental_pool_history ON hr_parental_pool_history (tenant_id, pool_id, changed_at);

CREATE OR REPLACE FUNCTION hr_parental_pool_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The parental leave pool history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_parental_pool_history_locked ON hr_parental_pool_history;
CREATE TRIGGER trg_hr_parental_pool_history_locked BEFORE UPDATE OR DELETE ON hr_parental_pool_history
    FOR EACH ROW EXECUTE FUNCTION hr_parental_pool_history_locked();
