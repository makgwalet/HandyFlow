-- HR audit 2.8: payslips by e-mail, and a log of every attempt.
--
-- E-mailing is OFF until a payroll configurer turns it on (with a reason, kept in history). The log is append-only: each attempt is a row, never edited.

CREATE TABLE IF NOT EXISTS hr_payslip_delivery_settings (
    tenant_id     UUID      PRIMARY KEY REFERENCES tenants(id),
    email_enabled BOOLEAN   NOT NULL DEFAULT FALSE,
    set_by        UUID,
    set_at        TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS hr_payslip_delivery_settings_history (
    id          UUID      PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID      NOT NULL REFERENCES tenants(id),
    old_enabled BOOLEAN,
    new_enabled BOOLEAN   NOT NULL,
    reason      TEXT      NOT NULL CHECK (char_length(btrim(reason)) >= 5),
    changed_by  UUID,
    changed_at  TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS hr_payslip_email_log (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants(id),
    pay_run_id  UUID         NOT NULL,
    payslip_id  UUID         NOT NULL,
    employee_id UUID         NOT NULL,
    sent_to     VARCHAR(254),
    status      VARCHAR(10)  NOT NULL CHECK (status IN ('SENT','FAILED')),
    detail      VARCHAR(300),
    attempted_at TIMESTAMP   NOT NULL DEFAULT NOW(),
    attempted_by UUID
);
CREATE INDEX IF NOT EXISTS idx_hr_payslip_email_log_run ON hr_payslip_email_log (tenant_id, pay_run_id, payslip_id, attempted_at);

CREATE OR REPLACE FUNCTION hr_payslip_delivery_locked() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The payslip delivery history and log cannot be changed or deleted.' USING ERRCODE = '23514';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_payslip_delivery_history_locked ON hr_payslip_delivery_settings_history;
CREATE TRIGGER trg_hr_payslip_delivery_history_locked BEFORE UPDATE OR DELETE ON hr_payslip_delivery_settings_history
    FOR EACH ROW EXECUTE FUNCTION hr_payslip_delivery_locked();
DROP TRIGGER IF EXISTS trg_hr_payslip_email_log_locked ON hr_payslip_email_log;
CREATE TRIGGER trg_hr_payslip_email_log_locked BEFORE UPDATE OR DELETE ON hr_payslip_email_log
    FOR EACH ROW EXECUTE FUNCTION hr_payslip_delivery_locked();
