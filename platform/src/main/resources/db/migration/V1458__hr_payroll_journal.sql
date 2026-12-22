-- HR audit 3.4: post a finalised pay run to Accounting as one journal.
--
-- Off until the company turns it on and maps every line to an account code in its own chart of accounts. Nothing is posted by itself:
-- a person presses "Post to Accounting" on a finalised run, and a run is posted once. Every change to the mapping is kept with who and why.
-- Finalised pay runs and their payslips are never edited, so there is no reversal here: a mistake is corrected in Accounting.

CREATE TABLE IF NOT EXISTS hr_gl_settings (
    tenant_id            UUID         PRIMARY KEY REFERENCES tenants(id),
    enabled              BOOLEAN      NOT NULL DEFAULT FALSE,
    salaries_code        VARCHAR(20),
    employer_cost_code   VARCHAR(20),
    paye_code            VARCHAR(20),
    uif_code             VARCHAR(20),
    sdl_code             VARCHAR(20),
    net_pay_code         VARCHAR(20),
    deductions_code      VARCHAR(20),
    eti_code             VARCHAR(20),
    set_by               UUID,
    set_at               TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS hr_gl_settings_history (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants(id),
    old_values  TEXT,
    new_values  TEXT         NOT NULL,
    reason      TEXT         NOT NULL,
    changed_by  UUID,
    changed_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_hr_gl_settings_history ON hr_gl_settings_history (tenant_id, changed_at);

CREATE TABLE IF NOT EXISTS hr_gl_posting (
    tenant_id     UUID           NOT NULL REFERENCES tenants(id),
    pay_run_id    UUID           NOT NULL,
    journal_id    UUID,
    entry_number  VARCHAR(40),
    total         NUMERIC(14,2)  NOT NULL,
    posted_by     UUID,
    posted_at     TIMESTAMP      NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, pay_run_id)
);

CREATE OR REPLACE FUNCTION hr_gl_history_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The payroll journal history cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_gl_settings_history_locked ON hr_gl_settings_history;
CREATE TRIGGER trg_hr_gl_settings_history_locked BEFORE UPDATE OR DELETE ON hr_gl_settings_history
    FOR EACH ROW EXECUTE FUNCTION hr_gl_history_locked();

DROP TRIGGER IF EXISTS trg_hr_gl_posting_locked ON hr_gl_posting;
CREATE TRIGGER trg_hr_gl_posting_locked BEFORE UPDATE OR DELETE ON hr_gl_posting
    FOR EACH ROW EXECUTE FUNCTION hr_gl_history_locked();
