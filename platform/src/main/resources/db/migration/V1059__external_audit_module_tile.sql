-- External Audit (invite external auditors, engagements, evidence requests, queries, audit pack) had no home page tile and no
-- page: its screen was built but never shown anywhere. Same catalogue/trial-row gap as V1058. Repeatable.
INSERT INTO module_catalogue (key, name, description, monthly_price, icon, category, sort_order, is_active)
VALUES ('externalaudit', 'External Audit',
        'Give external auditors read-only access, run audit engagements, answer evidence requests and queries, and build the financial audit pack.',
        0, 'FileSearch', 'COMPLIANCE', 201, true)
ON CONFLICT (key) DO NOTHING;

-- Companies that already invited an auditor or set up an engagement get a trial so the tile appears.
INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT DISTINCT g.tenant_id, 'externalaudit', 'TRIAL', NOW() + INTERVAL '60 days'
FROM auditor_access_grants g WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = g.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;

INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT DISTINCT e.tenant_id, 'externalaudit', 'TRIAL', NOW() + INTERVAL '60 days'
FROM external_audit_engagements e WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = e.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;

-- The demo company, so it can be opened and tried.
INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT t.id, 'externalaudit', 'TRIAL', NOW() + INTERVAL '60 days'
FROM tenants t WHERE t.slug = 'zeta-earthmoving'
ON CONFLICT (tenant_id, module_key) DO NOTHING;
