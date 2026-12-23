-- HR: notes from the payroll team to one employee about one payslip. Nothing is shown to an employee unless payroll staff wrote it for them.
-- The internal pay run points are never copied here automatically. A note is shown only once the pay run is issued, and only to its own employee.
-- A note's words can never be changed or deleted; payroll staff can only withdraw it (who and when are kept). No ID numbers or tax figures are supplied by the system.

CREATE TABLE IF NOT EXISTS hr_payslip_notes (
    id           UUID          PRIMARY KEY,
    tenant_id    UUID          NOT NULL,
    pay_run_id   UUID          NOT NULL,
    employee_id  UUID          NOT NULL,
    note         VARCHAR(300)  NOT NULL CHECK (length(btrim(note)) >= 5),
    created_by   UUID,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    withdrawn_by UUID,
    withdrawn_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_hr_payslip_notes_run ON hr_payslip_notes (tenant_id, pay_run_id);
CREATE INDEX IF NOT EXISTS idx_hr_payslip_notes_employee ON hr_payslip_notes (tenant_id, employee_id, pay_run_id);

CREATE OR REPLACE FUNCTION hr_payslip_notes_locked() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'A payslip note cannot be deleted.' USING ERRCODE = '23514';
    END IF;
    IF OLD.withdrawn_at IS NOT NULL
       OR NEW.id IS DISTINCT FROM OLD.id OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.pay_run_id IS DISTINCT FROM OLD.pay_run_id
       OR NEW.employee_id IS DISTINCT FROM OLD.employee_id OR NEW.note IS DISTINCT FROM OLD.note
       OR NEW.created_by IS DISTINCT FROM OLD.created_by OR NEW.created_at IS DISTINCT FROM OLD.created_at
       OR NEW.withdrawn_at IS NULL THEN
        RAISE EXCEPTION 'A payslip note can only be withdrawn, once.' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_hr_payslip_notes_locked ON hr_payslip_notes;
CREATE TRIGGER trg_hr_payslip_notes_locked BEFORE UPDATE OR DELETE ON hr_payslip_notes
    FOR EACH ROW EXECUTE FUNCTION hr_payslip_notes_locked();
