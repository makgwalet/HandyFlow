-- Who is affected when tenant_modules plus the price book become the only source of module access (finding C9).
-- Run it on the live database BEFORE V1523 is deployed. Every statement only reads. Send back all six results:
-- Plain SQL: works in any SQL editor and in psql. Run the whole file at once; each result names its section in the first column.
--
-- "Today" is the rule in EntitlementService: plan features, plan_modules, an unlimited plan, module_subscriptions or tenant_modules.
-- "New" is tenant_modules only: ACTIVE, TRIAL before its end date, or CANCELLED while paid time is left.
-- Sections 1 and 2 list what V1523 will write into tenant_modules as LEGACY, so that nobody loses it. Nothing in them needs doing before the
-- deployment, unless a company should NOT keep a module: switch that module off for it first.
-- Section 3 is who would be refused if the free-core rule is switched on; section 4 what changes with the 7 + 30 day stages. Both are off.

CREATE OR REPLACE TEMP VIEW held AS   -- what counts under the new rule
SELECT tm.tenant_id, LOWER(tm.module_key) AS module_key, tm.status, COALESCE(p.price_snapshot, mc.monthly_price, 0) AS price
  FROM tenant_modules tm
  LEFT JOIN module_catalogue mc ON mc.key = tm.module_key
  LEFT JOIN LATERAL (SELECT s.price_snapshot FROM tenant_module_subscriptions s
                      WHERE s.tenant_id = tm.tenant_id AND s.module_key = tm.module_key AND s.effective_from <= CURRENT_DATE
                        AND (s.effective_to IS NULL OR s.effective_to > CURRENT_DATE)
                      ORDER BY s.effective_from DESC LIMIT 1) p ON true
 WHERE tm.status = 'ACTIVE' OR (tm.status = 'TRIAL' AND tm.trial_ends_at > NOW()) OR (tm.status = 'CANCELLED' AND tm.access_until > NOW());

CREATE OR REPLACE TEMP VIEW old_grants AS   -- access that comes from one of the sources to be switched off
SELECT s.tenant_id, mc.key AS module_key, 'plan features' AS source FROM subscriptions s JOIN plans p ON p.id = s.plan_id
  JOIN (SELECT key FROM module_catalogue UNION SELECT unnest(ARRAY['crm', 'catalogue', 'projects', 'auditor', 'ap'])) mc ON p.features -> mc.key = 'true'::jsonb
UNION ALL
SELECT s.tenant_id, pm.module_key, 'plan_modules' FROM subscriptions s JOIN plan_modules pm ON pm.plan_id = s.plan_id
UNION ALL
SELECT s.tenant_id, mc.key, 'unlimited plan' FROM subscriptions s JOIN plans p ON p.id = s.plan_id AND p.included_module_count = -1 CROSS JOIN module_catalogue mc
UNION ALL
SELECT ms.tenant_id, LOWER(ms.module_key), 'module_subscriptions' FROM module_subscriptions ms WHERE ms.status = 'ACTIVE';

-- 1. SUMMARY: modules companies have only through an old source. V1523 keeps these as LEGACY, not invoiced
SELECT '1. SUMMARY' AS section, g.module_key, COUNT(DISTINCT g.tenant_id) AS companies, string_agg(DISTINCT g.source, ', ') AS from_today, MAX(mc.monthly_price) AS list_price
  FROM old_grants g JOIN subscriptions s ON s.tenant_id = g.tenant_id AND s.status IN ('PILOT', 'ACTIVE', 'PAST_DUE')
  LEFT JOIN module_catalogue mc ON mc.key = g.module_key
 WHERE g.module_key NOT IN ('crm', 'invoicing', 'catalogue') AND NOT EXISTS (SELECT 1 FROM held h WHERE h.tenant_id = g.tenant_id AND h.module_key = g.module_key)
 GROUP BY g.module_key ORDER BY companies DESC, g.module_key;

-- 2. COMPANY BY COMPANY: the same, on one line each (last_sign_in helps tell real customers from test ones)
SELECT '2. COMPANY BY COMPANY' AS section, t.slug, t.name, s.status AS account, p.name AS plan, string_agg(DISTINCT g.module_key, ', ') AS kept_as_legacy,
       (SELECT max(r.created_at)::date FROM refresh_tokens r WHERE r.tenant_id = t.id) AS last_sign_in
  FROM old_grants g JOIN tenants t ON t.id = g.tenant_id JOIN subscriptions s ON s.tenant_id = t.id AND s.status IN ('PILOT', 'ACTIVE', 'PAST_DUE') JOIN plans p ON p.id = s.plan_id
 WHERE g.module_key NOT IN ('crm', 'invoicing', 'catalogue') AND NOT EXISTS (SELECT 1 FROM held h WHERE h.tenant_id = g.tenant_id AND h.module_key = g.module_key)
 GROUP BY t.id, t.slug, t.name, s.status, p.name ORDER BY last_sign_in DESC NULLS LAST, t.slug;

-- 3. FREE CORE: companies past their trial with no active priced module. They would lose CRM, Invoicing and Catalogue if the free-core rule is switched on
SELECT '3. FREE CORE' AS section, t.slug, t.name, s.status AS account,
       COALESCE((SELECT string_agg(h.module_key || ' (R' || h.price || ')', ', ') FROM held h WHERE h.tenant_id = t.id), 'no modules') AS modules_held,
       (SELECT max(r.created_at)::date FROM refresh_tokens r WHERE r.tenant_id = t.id) AS last_sign_in
  FROM tenants t JOIN subscriptions s ON s.tenant_id = t.id AND s.status IN ('PILOT', 'ACTIVE', 'PAST_DUE')
 WHERE NOT (s.status = 'PILOT' AND COALESCE(s.pilot_ends_at > NOW(), FALSE))
   AND NOT EXISTS (SELECT 1 FROM held h WHERE h.tenant_id = t.id AND h.price > 0 AND h.module_key NOT IN ('crm', 'invoicing', 'catalogue'))
 ORDER BY last_sign_in DESC NULLS LAST, t.slug;

-- 4. UNPAID: what each company with a failed payment can do today, and under the 7 + 30 day rule
SELECT '4. UNPAID' AS section, t.slug, t.name, s.status, s.past_due_since::date AS unpaid_since,
       CASE WHEN s.status = 'SUSPENDED' THEN 'nothing (every module answers 402)' ELSE 'everything' END AS today,
       CASE WHEN s.past_due_since IS NULL THEN 'UNKNOWN: no unpaid date, treated as restricted'
            WHEN s.past_due_since > NOW() - INTERVAL '7 days' THEN 'everything' WHEN s.past_due_since > NOW() - INTERVAL '37 days' THEN 'read-only' ELSE 'restricted' END AS new_rule
  FROM subscriptions s JOIN tenants t ON t.id = s.tenant_id WHERE s.status IN ('PAST_DUE', 'SUSPENDED') ORDER BY s.past_due_since NULLS FIRST, t.slug;

-- 5. ZERO PRICE: modules in use at R0. They do not count as a priced module
SELECT '5. ZERO PRICE' AS section, h.module_key, COUNT(*) AS companies FROM held h WHERE h.price = 0 AND h.module_key NOT IN ('crm', 'invoicing', 'catalogue') GROUP BY h.module_key ORDER BY companies DESC;

-- 6. GAPS: companies with no subscription row, and module keys that are not in the catalogue
SELECT '6. GAPS' AS section, 'no subscription row' AS gap, t.slug AS what, 1 AS companies FROM tenants t WHERE NOT EXISTS (SELECT 1 FROM subscriptions s WHERE s.tenant_id = t.id)
UNION ALL
SELECT '6. GAPS', 'key not in catalogue', tm.module_key, COUNT(*)::int FROM tenant_modules tm WHERE NOT EXISTS (SELECT 1 FROM module_catalogue mc WHERE mc.key = tm.module_key) GROUP BY tm.module_key
 ORDER BY 2, 3;
