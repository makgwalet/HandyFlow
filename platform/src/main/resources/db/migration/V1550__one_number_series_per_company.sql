-- Recruitment Agency, Payroll Bureau, Collections Agency and Legal Practice number their invoices in one series for the company. The first two used one series for each client, so two
-- clients of the same agency both got number 1; Legal Practice counted its invoices. This starts each company's new series above the highest number it has used, whatever the client.
-- No invoice that exists changes. The new code gives the numbers; the unique keys follow in V1551.
--
-- The digits at the end count: RAI00012 and INV-2026-00012 are 12. The old series for each client stay in the table, unused.
--
-- Way back: none needed. The old code does not read these four rows. To remove them:
--   DELETE FROM tenant_number_sequences WHERE sequence_name IN ('RECRUITMENTAGENCY_INVOICE', 'PAYROLLBUREAU_FEENOTE', 'COLLECTIONSAGENCY_INVOICE', 'LEGALPRACTICE_INVOICE');
--   DELETE FROM flyway_schema_history WHERE version = '1550';

INSERT INTO tenant_number_sequences (tenant_id, sequence_name, last_value, updated_at)
SELECT tenant_id, series, max(used), now() FROM (
    SELECT tenant_id, 'RECRUITMENTAGENCY_INVOICE' AS series, substring(invoice_number FROM '(\d{1,12})$')::bigint AS used FROM reca_invoices
    UNION ALL SELECT tenant_id, 'PAYROLLBUREAU_FEENOTE', substring(invoice_number FROM '(\d{1,12})$')::bigint FROM pay_fee_notes
    UNION ALL SELECT tenant_id, 'COLLECTIONSAGENCY_INVOICE', substring(invoice_number FROM '(\d{1,12})$')::bigint FROM collagency_commission_invoices
    UNION ALL SELECT tenant_id, 'LEGALPRACTICE_INVOICE', substring(invoice_number FROM '(\d{1,12})$')::bigint FROM lp_invoices
) u WHERE used IS NOT NULL GROUP BY tenant_id, series
ON CONFLICT (tenant_id, sequence_name) DO UPDATE SET last_value = GREATEST(tenant_number_sequences.last_value, EXCLUDED.last_value), updated_at = now();
