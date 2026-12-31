-- Invoice numbers that a company has used more than once. Reads only. Run it as it is in any SQL window, over all companies, before V1551 (it also works after).
-- One line for each repeated number, and one line for each kind of invoice that has none, so that an empty result cannot be mistaken for a query that did not run.
-- "invoices" lists client, date, status, total and what is paid, oldest first: the first keeps its place in the key, the others wait for a decision (DOCUMENT_NUMBERS.md).

WITH i AS (
    SELECT 1 AS o, 'Recruitment Agency invoices' AS kind, tenant_id, invoice_number, client_id::text AS client, invoice_date AS issued, total AS total, amount_paid AS paid, status::text AS status, created_at FROM reca_invoices WHERE invoice_number IS NOT NULL
    UNION ALL SELECT 2 AS o, 'Payroll Bureau fee notes' AS kind, tenant_id, invoice_number, pay_client_id::text AS client, invoice_date AS issued, total AS total, amount_paid AS paid, status::text AS status, created_at FROM pay_fee_notes WHERE invoice_number IS NOT NULL
    UNION ALL SELECT 3 AS o, 'Legal Practice invoices' AS kind, tenant_id, invoice_number, client_id::text AS client, issue_date AS issued, total_amount AS total, amount_paid AS paid, status::text AS status, created_at FROM lp_invoices WHERE invoice_number IS NOT NULL
    UNION ALL SELECT 4 AS o, 'Insurance commission invoices' AS kind, tenant_id, invoice_number, client_id::text AS client, invoice_date AS issued, total AS total, amount_paid AS paid, status::text AS status, created_at FROM insbrok_commission_invoices WHERE invoice_number IS NOT NULL
    UNION ALL SELECT 5 AS o, 'Collections commission invoices' AS kind, tenant_id, invoice_number, client_id::text AS client, invoice_date AS issued, total AS total, amount_paid AS paid, status::text AS status, created_at FROM collagency_commission_invoices WHERE invoice_number IS NOT NULL
    UNION ALL SELECT 6 AS o, 'Property tax invoices and credit notes' AS kind, tenant_id, invoice_number, lease_id::text AS client, tx_date AS issued, amount AS total, NULL::numeric AS paid, tx_type::text AS status, created_at FROM lease_transactions WHERE invoice_number IS NOT NULL
), kinds AS (
    SELECT * FROM (VALUES (1, 'Recruitment Agency invoices'), (2, 'Payroll Bureau fee notes'), (3, 'Legal Practice invoices'), (4, 'Insurance commission invoices'), (5, 'Collections commission invoices'), (6, 'Property tax invoices and credit notes')) v(o, kind)
), repeated AS (
    SELECT o, tenant_id, invoice_number, count(*) AS times, count(DISTINCT client) AS clients, count(*) FILTER (WHERE status NOT IN ('DRAFT', 'CANCELLED')) AS sent,
           string_agg(left(client, 8) || ' ' || issued || ' ' || status || ' ' || total || COALESCE(' paid ' || paid, ''), '; ' ORDER BY created_at) AS invoices
      FROM i GROUP BY o, tenant_id, invoice_number HAVING count(*) > 1
)
SELECT k.kind, (SELECT count(*) FROM i WHERE i.o = k.o) AS invoices_read, t.name AS company, r.invoice_number, COALESCE(r.times, 0) AS times, r.clients, r.sent AS sent_or_paid, r.invoices
  FROM kinds k LEFT JOIN repeated r ON r.o = k.o LEFT JOIN tenants t ON t.id = r.tenant_id
 ORDER BY k.o, t.name, r.invoice_number;
