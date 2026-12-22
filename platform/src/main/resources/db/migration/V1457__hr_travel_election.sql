-- HR audit 3.3: the taxable share of a travel allowance for one employee, where it differs from the tax year's share.
--
-- With no row for an employee nothing changes: the tax year's share applies, as before. A row holds the share (more than 0, up to 1) that
-- payroll uses for that person instead. Every change is kept with who and why. Which share is right for a person depends on how the allowance
-- is paid and used: ask your payroll or tax adviser.

CREATE TABLE IF NOT EXISTS hr_travel_election (
    tenant_id    UUID          NOT NULL REFERENCES tenants(id),
    employee_id  UUID          NOT NULL,
    taxable_pct  NUMERIC(5,4)  NOT NULL CHECK (taxable_pct > 0 AND taxable_pct <= 1),
    set_by       UUID,
    set_at       TIMESTAMP     NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, employee_id)
);

CREATE TABLE IF NOT EXISTS hr_travel_election_history (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL REFERENCES tenants(id),
    employee_id  UUID         NOT NULL,
    old_pct      NUMERIC(5,4),
    new_pct      NUMERIC(5,4),
    reason       TEXT         NOT NULL,
    changed_by   UUID,
    changed_at   TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_travel_election_history ON hr_travel_election_history (tenant_id, employee_id, changed_at);

CREATE OR REPLACE FUNCTION hr_travel_election_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The travel allowance election history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_travel_election_history_locked ON hr_travel_election_history;
CREATE TRIGGER trg_hr_travel_election_history_locked BEFORE UPDATE OR DELETE ON hr_travel_election_history
    FOR EACH ROW EXECUTE FUNCTION hr_travel_election_history_locked();
