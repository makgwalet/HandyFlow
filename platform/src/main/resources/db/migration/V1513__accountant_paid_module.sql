-- Accountant becomes a paid module with its own catalogue row (patch 1025). Owner decision, 26 Dec 2026: make it a paid module now (reverses M5).
-- 1) The catalogue row. The price stays 0: pricing is the owner's decision, and the per-client rates and editions in the Accountant plan are not loaded.
-- 2) A module row, ACTIVE, for every company that already has an accountant profile or any client, so no practice that uses it today loses it.
--    (A TRIAL row would stop being accessible when its date passes; these practices were not on a trial.)
-- Companies that never used the module get no row and no longer see it until it is activated for them. Repeatable.
INSERT INTO module_catalogue (key, name, description, monthly_price, icon, category, sort_order, is_active)
VALUES ('accountant', 'Accountant',
        'Practice management for firms that serve clients: client portfolio, FICA profiles and risk, workpapers and sign-off, client journals, tax deadlines, engagement letters, recurring services, fee notes and time, and a client portal.',
        0, 'Briefcase', 'FINANCE', 216, true)
ON CONFLICT (key) DO NOTHING;

INSERT INTO tenant_modules (tenant_id, module_key, status)
SELECT DISTINCT u.tenant_id, 'accountant', 'ACTIVE'
FROM (SELECT tenant_id FROM accountant_profiles UNION SELECT tenant_id FROM acc_clients) u
WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = u.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;
