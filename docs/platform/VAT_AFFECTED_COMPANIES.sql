-- Companies for which "VAT in every module" would change something. Reads only. Run it as it is in any SQL window, over all companies, before or after the change.
-- One line for each company and module that has invoices. Nothing changes for a company until its administrator switches it on.
--   status_today       what Settings, Company VAT says; "not set" must be answered first
--   what_would_change  for new invoices only

WITH made AS (
    SELECT 'Bookkeeping' AS module, tenant_id, issue_date AS day, vat_amount FROM bk_invoices
    UNION ALL SELECT 'Training Provider' AS module, tenant_id, issue_date AS day, vat_amount FROM trainprov_invoices
    UNION ALL SELECT 'Warehousing' AS module, tenant_id, invoice_date AS day, vat_amount FROM whse_billing_invoices
    UNION ALL SELECT 'Collections Agency' AS module, tenant_id, invoice_date AS day, vat_amount FROM collagency_commission_invoices
    UNION ALL SELECT 'Recruitment Agency' AS module, tenant_id, invoice_date AS day, vat_amount FROM reca_invoices
    UNION ALL SELECT 'Booking Agency' AS module, tenant_id, invoice_date AS day, vat_amount FROM booka_invoices
    UNION ALL SELECT 'Payroll Bureau' AS module, tenant_id, invoice_date AS day, vat_amount FROM pay_fee_notes
    UNION ALL SELECT 'Legal Practice' AS module, tenant_id, issue_date AS day, vat_amount FROM lp_invoices
    UNION ALL SELECT 'Facilities' AS module, tenant_id, issue_date AS day, vat_amount FROM fm_invoices
    UNION ALL SELECT 'Insurance Brokerage' AS module, tenant_id, invoice_date AS day, vat_amount FROM insbrok_commission_invoices
    UNION ALL SELECT 'Accountant' AS module, tenant_id, invoice_date AS day, vat_amount FROM acc_fee_notes
), setting AS (
    SELECT DISTINCT ON (tenant_id) tenant_id, vat_registered, standard_rate FROM invoicing_vat_settings
     WHERE cancelled_at IS NULL AND effective_from <= (now() AT TIME ZONE 'Africa/Johannesburg')::date ORDER BY tenant_id, effective_from DESC
)
SELECT t.name AS company, m.module, count(*) AS invoices, count(*) FILTER (WHERE m.vat_amount > 0) AS with_vat, max(m.day) AS last_invoice,
       CASE WHEN s.tenant_id IS NULL THEN 'not set' WHEN s.vat_registered THEN 'registered, ' || s.standard_rate || '%' ELSE 'not registered' END AS status_today,
       COALESCE(NULLIF(t.vat_number, ''), 'none') AS vat_number,
       CASE WHEN s.tenant_id IS NULL THEN 'first save the VAT status' || CASE WHEN count(*) FILTER (WHERE m.vat_amount > 0) > 0 AND COALESCE(t.vat_number, '') = '' THEN '. CHECK: it charged VAT and has no VAT number' ELSE '' END
            WHEN NOT s.vat_registered AND count(*) FILTER (WHERE m.vat_amount > 0) > 0 THEN 'STOPS charging VAT. CHECK the invoices that had VAT'
            WHEN s.vat_registered AND count(*) FILTER (WHERE m.vat_amount = 0) > 0 AND m.module IN ('Warehousing', 'Training Provider', 'Collections Agency') THEN 'starts charging VAT once the tax adviser has answered'
            WHEN s.vat_registered AND count(*) FILTER (WHERE m.vat_amount = 0) > 0 AND m.module <> 'Insurance Brokerage' THEN 'STARTS charging VAT: tell the clients first'
            ELSE 'nothing visible' END AS what_would_change
  FROM made m JOIN tenants t ON t.id = m.tenant_id LEFT JOIN setting s ON s.tenant_id = m.tenant_id
 GROUP BY t.id, t.name, t.vat_number, m.module, s.tenant_id, s.vat_registered, s.standard_rate
 ORDER BY t.name, m.module;
