-- Auditor Practice is its own module again (key 'auditpractice'), apart from External Audit.
-- External Audit is for a business being audited (invite auditors, evidence requests, queries, audit pack).
-- Auditor Practice is for an audit firm (clients, engagements, methodology, workpapers). The two were merged under
-- 'externalaudit' in V1214, which put firm screens in front of businesses and business screens in front of firms.
-- The price stays 0: pricing is the owner's decision. Re-runnable.

-- The catalogue row for the firm side is offered again, under its new name.
INSERT INTO module_catalogue (key, name, description, monthly_price, icon, category, sort_order, is_active)
VALUES ('auditpractice', 'Auditor Practice', 'x', 0, 'FileSearch', 'COMPLIANCE', 202, true)
ON CONFLICT (key) DO NOTHING;

UPDATE module_catalogue
   SET name = 'Auditor Practice',
       description = 'For audit firms: firm profile, staff, clients and their entities, engagements, planning, evidence, workpapers, reporting, methodology and quality management.',
       active = true, is_active = true
 WHERE key = 'auditpractice';

UPDATE module_catalogue
   SET description = 'For a business being audited: give external auditors read-only access, link your audit firm, run audit engagements, answer evidence requests and queries, and build the financial audit pack.'
 WHERE key = 'externalaudit';

-- The firm permissions belong to Auditor Practice again.
UPDATE permissions SET module_key = 'auditpractice' WHERE name IN ('AUDITPRACTICE_READ', 'AUDITPRACTICE_MANAGE', 'AUDITPRACTICE_ADMIN');

-- Every business that has started a firm profile keeps its firm workspace, under the new module.
INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT f.tenant_id, 'auditpractice',
       COALESCE((SELECT tm.status FROM tenant_modules tm WHERE tm.tenant_id = f.tenant_id AND tm.module_key = 'externalaudit'), 'TRIAL'),
       COALESCE((SELECT tm.trial_ends_at FROM tenant_modules tm WHERE tm.tenant_id = f.tenant_id AND tm.module_key = 'externalaudit'), NOW() + INTERVAL '60 days')
  FROM ap_firms f
 WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = f.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;
