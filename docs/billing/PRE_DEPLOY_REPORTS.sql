-- Run on the live database BEFORE deploying V1520 to V1522. Every statement only reads.
--   psql "$DATABASE_URL" -f docs/billing/PRE_DEPLOY_REPORTS.sql

\echo '1. Companies with more than one live invoice for a month. V1520 stops until this is empty: void the extra ones in the admin portal.'
SELECT tenant_id, min(tenant_name) AS company, period_year, period_month, count(*) AS invoices,
       string_agg(invoice_number || ' (' || status || ', R' || total || ')', ', ' ORDER BY created_at) AS which
  FROM admin_tenant_invoices
 WHERE status <> 'VOID'
 GROUP BY tenant_id, period_year, period_month
HAVING count(*) > 1
 ORDER BY company, period_year, period_month;

\echo '2. Modules a company still has although they were cancelled, suspended or out of trial. After deploying: GET /api/v1/admin/billing-checks/module-mismatches, then close the ones you agree with.'
SELECT ms.id, t.slug, t.name, ms.module_key, COALESCE(tm.status, 'NO RECORD') AS module_status, tm.trial_ends_at, tm.access_until
  FROM module_subscriptions ms
  JOIN tenants t ON t.id = ms.tenant_id
  LEFT JOIN tenant_modules tm ON tm.tenant_id = ms.tenant_id AND LOWER(tm.module_key) = LOWER(ms.module_key)
 WHERE ms.status = 'ACTIVE'
   AND (tm.id IS NULL
        OR (tm.status = 'TRIAL' AND (tm.trial_ends_at IS NULL OR tm.trial_ends_at <= NOW()))
        OR tm.status IN ('CANCELLED', 'SUSPENDED'))
 ORDER BY t.slug, ms.module_key;

\echo '3. Trials that have already run out. These companies lose the module when you deploy and get the trial-ended e-mail at 01:45 that night. To give one more time, extend its trial or activate the module first.'
SELECT t.slug, t.name, s.status AS account, tm.module_key, tm.trial_ends_at
  FROM tenant_modules tm
  JOIN tenants t ON t.id = tm.tenant_id
  LEFT JOIN subscriptions s ON s.tenant_id = tm.tenant_id
 WHERE tm.status = 'TRIAL' AND tm.trial_ends_at <= NOW()
 ORDER BY t.slug, tm.module_key;

\echo '4. Trials with no end date. They no longer count as access. Extend the trial or activate the module to restore it.'
SELECT t.slug, t.name, tm.module_key, tm.activated_at
  FROM tenant_modules tm JOIN tenants t ON t.id = tm.tenant_id
 WHERE tm.status = 'TRIAL' AND tm.trial_ends_at IS NULL
 ORDER BY t.slug, tm.module_key;
