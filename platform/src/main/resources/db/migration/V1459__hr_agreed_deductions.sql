-- HR audit 3.5 (first part): agreed deductions from net pay (loan repayments, union dues, garnishee / emolument attachment orders, staff purchases).
--
-- Nothing changes until one is entered: with no deduction, pay runs behave as before. A deduction is taken from net pay, after tax, so PAYE, UIF
-- and SDL are not touched. It cannot be entered without the consent or order it rests on being named, and every step is kept with who and why.
-- What a run took is kept per run and replaced when that run is calculated again; the balance owed is the total less what runs took.

CREATE TABLE IF NOT EXISTS hr_deductions (
    id           UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID           NOT NULL REFERENCES tenants(id),
    employee_id  UUID           NOT NULL,
    kind         VARCHAR(20)    NOT NULL CHECK (kind IN ('LOAN','UNION_DUES','GARNISHEE','STAFF_PURCHASE','OTHER')),
    description  VARCHAR(200)   NOT NULL,
    instalment   NUMERIC(12,2)  NOT NULL CHECK (instalment > 0),
    total_owed   NUMERIC(12,2)  CHECK (total_owed IS NULL OR total_owed > 0),
    start_date   DATE           NOT NULL,
    priority     INTEGER        NOT NULL DEFAULT 100 CHECK (priority BETWEEN 1 AND 1000),
    consent_ref  VARCHAR(300)   NOT NULL,
    status       VARCHAR(12)    NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','PAUSED','CANCELLED')),
    created_by   UUID,
    created_at   TIMESTAMP      NOT NULL DEFAULT NOW(),
    ended_at     TIMESTAMP,
    end_reason   VARCHAR(300)
);
CREATE INDEX IF NOT EXISTS idx_hr_deductions_employee ON hr_deductions (tenant_id, employee_id, status);

CREATE TABLE IF NOT EXISTS hr_deduction_takes (
    id            UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID           NOT NULL REFERENCES tenants(id),
    deduction_id  UUID           NOT NULL REFERENCES hr_deductions(id),
    pay_run_id    UUID           NOT NULL,
    employee_id   UUID           NOT NULL,
    amount        NUMERIC(12,2)  NOT NULL CHECK (amount > 0),
    due           NUMERIC(12,2)  NOT NULL CHECK (due > 0),
    created_at    TIMESTAMP      NOT NULL DEFAULT NOW(),
    UNIQUE (deduction_id, pay_run_id)
);
CREATE INDEX IF NOT EXISTS idx_hr_deduction_takes_run ON hr_deduction_takes (tenant_id, pay_run_id);

CREATE TABLE IF NOT EXISTS hr_deduction_events (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL REFERENCES tenants(id),
    deduction_id  UUID         NOT NULL REFERENCES hr_deductions(id),
    event         VARCHAR(20)  NOT NULL CHECK (event IN ('ENTERED','PAUSED','RESUMED','CANCELLED','CHANGED','FILE_ADDED','FILE_REMOVED')),
    detail        TEXT,
    reason        TEXT,
    actor         UUID,
    at            TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_deduction_events ON hr_deduction_events (tenant_id, deduction_id, at);

CREATE OR REPLACE FUNCTION hr_deduction_events_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The agreed deductions history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_deduction_events_locked ON hr_deduction_events;
CREATE TRIGGER trg_hr_deduction_events_locked BEFORE UPDATE OR DELETE ON hr_deduction_events
    FOR EACH ROW EXECUTE FUNCTION hr_deduction_events_locked();

-- The part of a payslip's "other deductions" that is agreed deductions (the rest is recovery of overpayments).
ALTER TABLE hr_payslips ADD COLUMN IF NOT EXISTS agreed_deductions NUMERIC(12,2) NOT NULL DEFAULT 0;
