-- Warehousing numbered its invoices for each client, as the modules of V1550 did. Its table has a key on company and number, so the first invoice of a second client was refused.
-- This starts one series for each company above the highest number used. No invoice that exists changes, and the key is there already.
--
-- Way back: none needed, the old code does not read this row. To remove it:
--   DELETE FROM tenant_number_sequences WHERE sequence_name = 'WAREHOUSING_INVOICE'; DELETE FROM flyway_schema_history WHERE version = '1552';

INSERT INTO tenant_number_sequences (tenant_id, sequence_name, last_value, updated_at)
SELECT tenant_id, 'WAREHOUSING_INVOICE', max(substring(invoice_number FROM '(\d{1,12})$')::bigint), now() FROM whse_billing_invoices WHERE invoice_number ~ '\d$' GROUP BY tenant_id
ON CONFLICT (tenant_id, sequence_name) DO UPDATE SET last_value = GREATEST(tenant_number_sequences.last_value, EXCLUDED.last_value), updated_at = now();
