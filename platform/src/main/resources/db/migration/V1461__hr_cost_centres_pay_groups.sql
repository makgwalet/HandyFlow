-- HR audit 3.13: cost centres and pay groups.
--
-- Nothing changes until one is set up. An employee with no cost centre or pay group is treated exactly as before. A pay run with no group covers
-- everyone, as before. A run limited to a group covers only that group's members. Each run keeps the cost centre of every person on it as it
-- was when the run was calculated, so a later move never changes a finished run.

CREATE TABLE IF NOT EXISTS hr_cost_centres (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants(id),
    code        VARCHAR(20)  NOT NULL CHECK (char_length(btrim(code)) >= 1),
    name        VARCHAR(100) NOT NULL CHECK (char_length(btrim(name)) >= 1),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by  UUID,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_hr_cost_centres_code ON hr_cost_centres (tenant_id, lower(code));

CREATE TABLE IF NOT EXISTS hr_pay_groups (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants(id),
    name        VARCHAR(100) NOT NULL CHECK (char_length(btrim(name)) >= 1),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by  UUID,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_hr_pay_groups_name ON hr_pay_groups (tenant_id, lower(name));

CREATE TABLE IF NOT EXISTS hr_employee_assignment (
    tenant_id       UUID       NOT NULL REFERENCES tenants(id),
    employee_id     UUID       NOT NULL,
    cost_centre_id  UUID       REFERENCES hr_cost_centres(id),
    pay_group_id    UUID       REFERENCES hr_pay_groups(id),
    set_by          UUID,
    set_at          TIMESTAMP  NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, employee_id)
);

CREATE TABLE IF NOT EXISTS hr_employee_assignment_history (
    id                 UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID         NOT NULL REFERENCES tenants(id),
    employee_id        UUID         NOT NULL,
    old_cost_centre_id UUID,
    new_cost_centre_id UUID,
    old_pay_group_id   UUID,
    new_pay_group_id   UUID,
    reason             TEXT         NOT NULL,
    changed_by         UUID,
    changed_at         TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_employee_assignment_history ON hr_employee_assignment_history (tenant_id, employee_id, changed_at);

CREATE OR REPLACE FUNCTION hr_employee_assignment_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The cost centre and pay group history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_employee_assignment_history_locked ON hr_employee_assignment_history;
CREATE TRIGGER trg_hr_employee_assignment_history_locked BEFORE UPDATE OR DELETE ON hr_employee_assignment_history
    FOR EACH ROW EXECUTE FUNCTION hr_employee_assignment_history_locked();

-- The group a pay run is limited to. No row: the run covers everyone.
CREATE TABLE IF NOT EXISTS hr_pay_run_scope (
    tenant_id     UUID NOT NULL REFERENCES tenants(id),
    pay_run_id    UUID NOT NULL,
    pay_group_id  UUID NOT NULL REFERENCES hr_pay_groups(id),
    PRIMARY KEY (tenant_id, pay_run_id)
);

-- The cost centre of each person on a run, as it was when the run was calculated. No row: no cost centre.
CREATE TABLE IF NOT EXISTS hr_run_cost_centre (
    tenant_id       UUID NOT NULL REFERENCES tenants(id),
    pay_run_id      UUID NOT NULL,
    employee_id     UUID NOT NULL,
    cost_centre_id  UUID NOT NULL REFERENCES hr_cost_centres(id),
    PRIMARY KEY (tenant_id, pay_run_id, employee_id)
);
