-- Payroll Bureau was never added to module_catalogue (no earlier migration seeds it), so a tenant could not activate it
-- from the module screens and the HandyFlow home page only shows a module that has a tenant_modules row.
-- 1) put the module in the catalogue; 2) give a trial row to every tenant that already has bureau clients and no row yet,
-- so the tile appears for tenants that were already using it. Repeatable.
INSERT INTO module_catalogue (key, name, description, monthly_price, icon, category, sort_order, is_active)
VALUES ('payrollbureau', 'Payroll Bureau',
        'Run payroll for client companies: employees, pay runs, SARS filing, client approval and portal, fee notes and profitability.',
        0, 'Banknote', 'FINANCE', 215, true)
ON CONFLICT (key) DO NOTHING;

INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT DISTINCT c.tenant_id, 'payrollbureau', 'TRIAL', NOW() + INTERVAL '60 days'
FROM pay_clients c
WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = c.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;
