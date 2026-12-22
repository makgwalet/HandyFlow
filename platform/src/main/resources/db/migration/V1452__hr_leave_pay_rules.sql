-- HR audit 2.6: what a company pays for maternity, paternity, study and parental leave.
--
-- Until a company sets a rule, nothing changes: those leave types stay paid in full and only UNPAID leave is deducted, as before.
-- A rule is FULL (paid in full), NONE (not paid) or PERCENT (paid at a percentage of normal pay; 0 and 100 are NONE and FULL).
-- The rule applies to pay runs calculated after it is set. A finalised run is never recalculated by it.
-- Every change is kept in an append-only history with who and why.
--
-- This also lets the leave ledger hold PARENTAL leave. Days of it are granted to an employee by an HR adjustment, as study leave is.

CREATE TABLE IF NOT EXISTS hr_leave_pay_rules (
    tenant_id   UUID         NOT NULL REFERENCES tenants(id),
    leave_type  VARCHAR(30)  NOT NULL CHECK (leave_type IN ('MATERNITY','PATERNITY','STUDY','PARENTAL')),
    pay_mode    VARCHAR(10)  NOT NULL CHECK (pay_mode IN ('FULL','NONE','PERCENT')),
    pay_percent NUMERIC(5,2),
    set_by      UUID,
    set_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, leave_type),
    CONSTRAINT ck_hr_leave_pay_percent CHECK (
        (pay_mode = 'PERCENT' AND pay_percent IS NOT NULL AND pay_percent > 0 AND pay_percent < 100)
        OR (pay_mode <> 'PERCENT' AND pay_percent IS NULL))
);

CREATE TABLE IF NOT EXISTS hr_leave_pay_rule_history (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants(id),
    leave_type  VARCHAR(30)  NOT NULL,
    old_mode    VARCHAR(10),
    old_percent NUMERIC(5,2),
    new_mode    VARCHAR(10)  NOT NULL,
    new_percent NUMERIC(5,2),
    reason      TEXT         NOT NULL,
    changed_by  UUID,
    changed_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_leave_pay_rule_history ON hr_leave_pay_rule_history (tenant_id, leave_type, changed_at);

CREATE OR REPLACE FUNCTION hr_leave_pay_rule_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The leave pay rule history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_leave_pay_rule_history_locked ON hr_leave_pay_rule_history;
CREATE TRIGGER trg_hr_leave_pay_rule_history_locked BEFORE UPDATE OR DELETE ON hr_leave_pay_rule_history
    FOR EACH ROW EXECUTE FUNCTION hr_leave_pay_rule_history_locked();

-- PARENTAL joins the leave types the ledger and balances accept. The check constraints on the leave type are replaced by name-independent lookup.
DO $$
DECLARE c RECORD;
BEGIN
    FOR c IN SELECT con.conname, rel.relname
             FROM pg_constraint con JOIN pg_class rel ON rel.oid = con.conrelid
             WHERE con.contype = 'c' AND rel.relname IN ('hr_leave_ledger', 'hr_leave_balances')
               AND pg_get_constraintdef(con.oid) LIKE '%leave_type%' AND pg_get_constraintdef(con.oid) LIKE '%MATERNITY%'
    LOOP
        EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', c.relname, c.conname);
    END LOOP;
END $$;

ALTER TABLE hr_leave_ledger ADD CONSTRAINT ck_hr_leave_ledger_type
    CHECK (leave_type IN ('ANNUAL','SICK','FAMILY_RESPONSIBILITY','MATERNITY','PATERNITY','UNPAID','STUDY','PARENTAL'));
ALTER TABLE hr_leave_balances ADD CONSTRAINT ck_hr_leave_balances_type
    CHECK (leave_type IN ('ANNUAL','SICK','FAMILY_RESPONSIBILITY','MATERNITY','PATERNITY','UNPAID','STUDY','PARENTAL'));
