-- HR audit 3.9: a pay run now reads every person's earlier payslips for the tax year in one grouped question. This index serves it.
-- It changes no data and no behaviour.
CREATE INDEX IF NOT EXISTS idx_hr_payslips_tenant_taxyear ON hr_payslips (tenant_id, tax_year, employee_id);
