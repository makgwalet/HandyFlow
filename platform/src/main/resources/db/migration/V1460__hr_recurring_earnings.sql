-- HR audit 3.5 (second part): recurring taxable earnings (regular allowances) paid with each pay.
--
-- Nothing changes until one is entered. An allowance is part of the month's remuneration: PAYE, UIF and SDL are worked on it like salary, it is
-- shown on the payslip as "Other earnings", and the tax certificate carries it as other taxable allowances. It follows the days paid in a part
-- month, like a travel allowance. Every step is kept with who and why; an allowance is ended or cancelled, never deleted.

CREATE TABLE IF NOT EXISTS hr_recurring_earnings (
    id           UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID           NOT NULL REFERENCES tenants(id),
    employee_id  UUID           NOT NULL,
    description  VARCHAR(200)   NOT NULL,
    amount       NUMERIC(12,2)  NOT NULL CHECK (amount > 0),
    start_date   DATE           NOT NULL,
    end_date     DATE,
    basis        VARCHAR(300)   NOT NULL CHECK (char_length(btrim(basis)) >= 5),
    status       VARCHAR(12)    NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','PAUSED','CANCELLED')),
    created_by   UUID,
    created_at   TIMESTAMP      NOT NULL DEFAULT NOW(),
    ended_at     TIMESTAMP,
    end_reason   VARCHAR(300),
    CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE INDEX IF NOT EXISTS idx_hr_recurring_earnings ON hr_recurring_earnings (tenant_id, employee_id, status);

CREATE TABLE IF NOT EXISTS hr_recurring_earning_events (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants(id),
    earning_id  UUID         NOT NULL REFERENCES hr_recurring_earnings(id),
    event       VARCHAR(20)  NOT NULL CHECK (event IN ('ENTERED','PAUSED','RESUMED','CANCELLED','CHANGED')),
    detail      TEXT,
    reason      TEXT,
    actor       UUID,
    at          TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_recurring_earning_events ON hr_recurring_earning_events (tenant_id, earning_id, at);

CREATE OR REPLACE FUNCTION hr_recurring_earning_events_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The recurring earnings history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_recurring_earning_events_locked ON hr_recurring_earning_events;
CREATE TRIGGER trg_hr_recurring_earning_events_locked BEFORE UPDATE OR DELETE ON hr_recurring_earning_events
    FOR EACH ROW EXECUTE FUNCTION hr_recurring_earning_events_locked();
