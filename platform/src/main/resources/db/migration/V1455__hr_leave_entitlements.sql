-- HR audit 3.6: leave entitlement that is not fixed at 15 annual / 30 sick / 3 family days, and leave days counted from a work schedule.
--
-- Nothing changes until a company or an employee is given figures: with no row, the rules stay 15, 30 and 3, and leave days stay Monday to Friday.
-- Figures are days a year (annual, family) and days in the 36-month cycle (sick). Lowering a figure later does not take days back
-- from the ledger; HR makes an adjustment if that is wanted. Every change is kept with who and why.

CREATE TABLE IF NOT EXISTS hr_leave_entitlement_company (
    tenant_id          UUID          PRIMARY KEY REFERENCES tenants(id),
    annual_days        NUMERIC(5,2)  CHECK (annual_days IS NULL OR (annual_days > 0 AND annual_days <= 60)),
    sick_days          NUMERIC(5,2)  CHECK (sick_days   IS NULL OR (sick_days   > 0 AND sick_days   <= 180)),
    family_days        NUMERIC(5,2)  CHECK (family_days IS NULL OR (family_days > 0 AND family_days <= 30)),
    count_by_schedule  BOOLEAN       NOT NULL DEFAULT FALSE,
    set_by             UUID,
    set_at             TIMESTAMP     NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS hr_leave_entitlement_employee (
    tenant_id    UUID          NOT NULL REFERENCES tenants(id),
    employee_id  UUID          NOT NULL,
    annual_days  NUMERIC(5,2)  CHECK (annual_days IS NULL OR (annual_days > 0 AND annual_days <= 60)),
    sick_days    NUMERIC(5,2)  CHECK (sick_days   IS NULL OR (sick_days   > 0 AND sick_days   <= 180)),
    family_days  NUMERIC(5,2)  CHECK (family_days IS NULL OR (family_days > 0 AND family_days <= 30)),
    set_by       UUID,
    set_at       TIMESTAMP     NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, employee_id)
);

CREATE TABLE IF NOT EXISTS hr_leave_entitlement_history (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL REFERENCES tenants(id),
    employee_id  UUID,
    scope        VARCHAR(10)  NOT NULL CHECK (scope IN ('COMPANY','EMPLOYEE')),
    old_values   TEXT,
    new_values   TEXT         NOT NULL,
    reason       TEXT         NOT NULL,
    changed_by   UUID,
    changed_at   TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_leave_entitlement_history ON hr_leave_entitlement_history (tenant_id, scope, changed_at);

CREATE OR REPLACE FUNCTION hr_leave_entitlement_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The leave entitlement history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_leave_entitlement_history_locked ON hr_leave_entitlement_history;
CREATE TRIGGER trg_hr_leave_entitlement_history_locked BEFORE UPDATE OR DELETE ON hr_leave_entitlement_history
    FOR EACH ROW EXECUTE FUNCTION hr_leave_entitlement_history_locked();
