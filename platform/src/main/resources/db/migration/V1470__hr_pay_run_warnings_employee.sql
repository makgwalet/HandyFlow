-- Pay run points can now be kept with the person they are about, so a payslip can show its own. Points saved before this, and points about the whole run,
-- have no person. Nothing else about the points changes.
ALTER TABLE hr_pay_run_warnings ADD COLUMN IF NOT EXISTS employee_id UUID;
CREATE INDEX IF NOT EXISTS idx_hr_pay_run_warnings_employee ON hr_pay_run_warnings (tenant_id, pay_run_id, employee_id);
