-- Follow-up to V1214. That script switched the old 'auditpractice' catalogue row off through the column is_active, but the tenant
-- catalogue (and so the module marketplace) reads the column named active, so the old module was still offered and could still be
-- switched on. Turn it off on both columns, and move any tenant that switched it on since to External Audit. Re-runnable.

UPDATE module_catalogue SET active = false, is_active = false WHERE key = 'auditpractice';

INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT tm.tenant_id, 'externalaudit', tm.status, tm.trial_ends_at
  FROM tenant_modules tm
 WHERE tm.module_key = 'auditpractice'
ON CONFLICT (tenant_id, module_key) DO NOTHING;

DELETE FROM tenant_modules WHERE module_key = 'auditpractice';
