-- One External Audit module. The audit firm's workspace (Audit Practice) was built under its own module key, 'auditpractice',
-- with no dashboard tile, so no one could reach it. It now lives inside 'externalaudit', beside "your auditors" (the business side).
-- The two sides are told apart by permissions: the firm workspace needs AUDITPRACTICE_READ. Re-runnable.

-- The firm permissions belong to the External Audit module.
UPDATE permissions SET module_key = 'externalaudit' WHERE name IN ('AUDITPRACTICE_READ', 'AUDITPRACTICE_MANAGE', 'AUDITPRACTICE_ADMIN');

-- Anyone who had Audit Practice switched on keeps access under External Audit.
INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT tm.tenant_id, 'externalaudit', tm.status, tm.trial_ends_at
  FROM tenant_modules tm
 WHERE tm.module_key = 'auditpractice'
ON CONFLICT (tenant_id, module_key) DO NOTHING;

-- A business that has already started a firm profile gets the module (and so the tile) too.
INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT f.tenant_id, 'externalaudit', 'TRIAL', NOW() + INTERVAL '60 days'
  FROM ap_firms f
 WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = f.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;

DELETE FROM tenant_modules WHERE module_key = 'auditpractice';

-- The catalogue lists one module. The price stays 0: pricing is the owner's decision.
UPDATE module_catalogue
   SET description = 'Two sides of an external audit. For a business being audited: give external auditors read-only access, run audit engagements, answer evidence requests and queries, and build the financial audit pack. For an audit firm: the firm profile, staff, clients, engagements, methodology, planning, evidence and workpapers.'
 WHERE key = 'externalaudit';
UPDATE module_catalogue SET is_active = false WHERE key = 'auditpractice';
