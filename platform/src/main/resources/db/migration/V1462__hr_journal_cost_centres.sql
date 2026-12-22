-- HR audit 3.13 (part 2): the payroll journal split by cost centre.
--
-- A cost centre can be given its own expense accounts for salaries and for the employer's UIF and SDL. With no row, or a blank code, the company's
-- own account (hr_gl_settings) is used, so nothing changes until someone maps a cost centre. Each change is kept with who and why.

CREATE TABLE IF NOT EXISTS hr_gl_cost_centre_accounts (
    tenant_id           UUID         NOT NULL REFERENCES tenants(id),
    cost_centre_id      UUID         NOT NULL REFERENCES hr_cost_centres(id),
    salaries_code       VARCHAR(20),
    employer_cost_code  VARCHAR(20),
    set_by              UUID,
    set_at              TIMESTAMP    NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, cost_centre_id)
);

CREATE TABLE IF NOT EXISTS hr_gl_cost_centre_accounts_history (
    id              UUID       PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID       NOT NULL REFERENCES tenants(id),
    cost_centre_id  UUID       NOT NULL,
    old_values      TEXT,
    new_values      TEXT,
    reason          TEXT       NOT NULL,
    changed_by      UUID,
    changed_at      TIMESTAMP  NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_gl_cost_centre_accounts_history ON hr_gl_cost_centre_accounts_history (tenant_id, cost_centre_id, changed_at);

CREATE OR REPLACE FUNCTION hr_gl_cost_centre_accounts_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The cost centre account history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_gl_cost_centre_accounts_history_locked ON hr_gl_cost_centre_accounts_history;
CREATE TRIGGER trg_hr_gl_cost_centre_accounts_history_locked BEFORE UPDATE OR DELETE ON hr_gl_cost_centre_accounts_history
    FOR EACH ROW EXECUTE FUNCTION hr_gl_cost_centre_accounts_history_locked();
