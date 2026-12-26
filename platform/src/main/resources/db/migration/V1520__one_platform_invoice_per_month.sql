-- V1520: one live platform invoice per company and month (audit finding H5).
--
-- If duplicates exist this stops with the list and changes nothing: only a person can say which invoice the customer was sent. Run section 1 of
-- docs/billing/PRE_DEPLOY_REPORTS.sql before deploying, and void the extra ones in the admin portal. A voided invoice does not count, so an
-- invoice can be voided and made again.
--
-- ROLLBACK:
--   DROP INDEX IF EXISTS ux_admin_tenant_invoices_period;
--   DELETE FROM flyway_schema_history WHERE version = '1520';

DO $$
DECLARE
    duplicates TEXT;
BEGIN
    SELECT string_agg(format('%s %s-%s: %s', tenant_name, period_year, lpad(period_month::text, 2, '0'), numbers), E'\n')
      INTO duplicates
      FROM (SELECT min(tenant_name) AS tenant_name, period_year, period_month,
                   string_agg(invoice_number || ' (' || status || ')', ', ' ORDER BY created_at) AS numbers
              FROM admin_tenant_invoices
             WHERE status <> 'VOID'
             GROUP BY tenant_id, period_year, period_month
            HAVING count(*) > 1) d;
    IF duplicates IS NOT NULL THEN
        RAISE EXCEPTION E'V1520 stopped: these companies have more than one live invoice for a month.\n%', duplicates
            USING HINT = 'Void the extra invoices, then start the server again.';
    END IF;
END $$;

CREATE UNIQUE INDEX ux_admin_tenant_invoices_period
    ON admin_tenant_invoices (tenant_id, period_year, period_month)
    WHERE status <> 'VOID';
