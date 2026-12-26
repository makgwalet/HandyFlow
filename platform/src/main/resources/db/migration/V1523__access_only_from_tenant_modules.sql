-- tenant_modules becomes the only record of which modules a company has (finding C9).
--
-- From this version the application no longer reads plan features, plan_modules, the unlimited plan or module_subscriptions for access. So that no
-- company loses anything (decision D-23: never silently remove an existing benefit), access that comes from one of those today is written down here:
--   legacy_access  the company has the module although it has not taken it itself. It is not invoiced: invoices count status ACTIVE only.
--   legacy_source  where it came from, for docs/commercial/10_ACCESS_SWITCH_REPORT.sql.
--   status LEGACY  a row that exists only for this; the company has never started the module, so it can still have its trial.
-- Access ends when the company cancels the module or staff switch it off, one at a time. A trial or a cancellation that runs out does not end it.
-- Rows that are ACTIVE are left alone. CRM, Invoicing and Catalogue are left out: they follow the free-core rule.
-- Cancelled companies are left out; suspended ones are included, because paying brings their access back.
--
-- Nothing is deleted. plan_modules, plans.features and module_subscriptions keep their data.
--
-- ROLLBACK (the previous version reads the old sources again, so nobody loses access):
--   DELETE FROM tenant_modules WHERE status = 'LEGACY';
--   ALTER TABLE tenant_modules DROP CONSTRAINT tenant_modules_status_check;
--   ALTER TABLE tenant_modules ADD CONSTRAINT tenant_modules_status_check CHECK (status IN ('TRIAL', 'ACTIVE', 'SUSPENDED', 'CANCELLED'));
--   ALTER TABLE tenant_modules DROP COLUMN legacy_access, DROP COLUMN legacy_source;
--   DELETE FROM flyway_schema_history WHERE version = '1523';

ALTER TABLE tenant_modules
    ADD COLUMN legacy_access BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN legacy_source VARCHAR(100);

COMMENT ON COLUMN tenant_modules.legacy_access IS 'Had this module through its old plan before V1523. Not invoiced. Ends when the company cancels it or staff switch it off.';

ALTER TABLE tenant_modules DROP CONSTRAINT tenant_modules_status_check;
ALTER TABLE tenant_modules ADD CONSTRAINT tenant_modules_status_check CHECK (status IN ('TRIAL', 'ACTIVE', 'SUSPENDED', 'CANCELLED', 'LEGACY'));

CREATE TEMP TABLE old_access ON COMMIT DROP AS
SELECT tenant_id, module_key, string_agg(DISTINCT source, ', ' ORDER BY source) AS source
  FROM (SELECT s.tenant_id, LOWER(mc.key) AS module_key, 'plan features' AS source
          FROM subscriptions s JOIN plans p ON p.id = s.plan_id JOIN module_catalogue mc ON p.features -> mc.key = 'true'::jsonb
        UNION ALL
        SELECT s.tenant_id, LOWER(pm.module_key), 'plan_modules' FROM subscriptions s JOIN plan_modules pm ON pm.plan_id = s.plan_id
        UNION ALL
        SELECT s.tenant_id, LOWER(mc.key), 'unlimited plan'
          FROM subscriptions s JOIN plans p ON p.id = s.plan_id AND p.included_module_count = -1 CROSS JOIN module_catalogue mc
        UNION ALL
        SELECT ms.tenant_id, LOWER(ms.module_key), 'module_subscriptions' FROM module_subscriptions ms WHERE ms.status = 'ACTIVE') g
 WHERE module_key NOT IN ('crm', 'customers', 'invoicing', 'catalogue')
   AND EXISTS (SELECT 1 FROM subscriptions s WHERE s.tenant_id = g.tenant_id AND s.status <> 'CANCELLED')
 GROUP BY tenant_id, module_key;

UPDATE tenant_modules tm
   SET legacy_access = TRUE, legacy_source = o.source
  FROM old_access o
 WHERE tm.tenant_id = o.tenant_id AND LOWER(tm.module_key) = o.module_key AND tm.status <> 'ACTIVE';

INSERT INTO tenant_modules (tenant_id, module_key, status, legacy_access, legacy_source)
SELECT o.tenant_id, o.module_key, 'LEGACY', TRUE, o.source
  FROM old_access o JOIN tenants t ON t.id = o.tenant_id
 WHERE NOT EXISTS (SELECT 1 FROM tenant_modules tm WHERE tm.tenant_id = o.tenant_id AND LOWER(tm.module_key) = o.module_key);
