-- Insurance Brokerage: commission invoice numbers become one running number per company (audit BRK-11).
-- Until now each client counted from IB-CI-00001, so two clients could hold the same number. From now on new invoices use the company
-- sequence IB_INV, which here is set to the highest number already issued, so new numbers continue after it.
-- Old invoices keep the numbers they have (duplicates already issued stay as they are). Safe to run again: it only ever raises the value.
INSERT INTO tenant_number_sequences (tenant_id, sequence_name, last_value, updated_at)
SELECT tenant_id, 'IB_INV', MAX((substring(invoice_number FROM '^IB-CI-([0-9]+)$'))::bigint), now()
FROM insbrok_commission_invoices
WHERE invoice_number ~ '^IB-CI-[0-9]+$'
GROUP BY tenant_id
ON CONFLICT (tenant_id, sequence_name)
DO UPDATE SET last_value = GREATEST(tenant_number_sequences.last_value, EXCLUDED.last_value), updated_at = now();
