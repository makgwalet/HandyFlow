-- An invoice number exists once in a company: the database refuses the second. Release the code of V1550 first; it gives numbers that do not repeat.
--
-- Invoices that already share a number are not changed. The first of them keeps its place in the key, so the number cannot be used again; each later one is marked with
-- number_repeated = TRUE and left out until a tax adviser has decided (docs/platform/DOCUMENT_NUMBERS.md). When one is settled:
--   UPDATE reca_invoices SET number_repeated = FALSE WHERE id = '...';   -- refused while the number is still taken
-- With no repeats, nothing is marked and the key covers every invoice, cancelled ones too.
--
-- Runs outside a transaction, so that the keys are built without locking the tables, and is safe to run again. If somebody makes a repeat between the marking and the build, the
-- build fails and nothing else changes: remove the failed line from flyway_schema_history (flyway repair) and start again.
--
-- Way back (only the keys; the code and the numbers stay):
--   DROP INDEX CONCURRENTLY uq_reca_invoices_tenant_number;
--   DROP INDEX CONCURRENTLY uq_pay_fee_notes_tenant_number;
--   DROP INDEX CONCURRENTLY uq_lp_invoices_tenant_number;
--   DROP INDEX CONCURRENTLY uq_insbrok_commission_invoices_tenant_number;
--   DROP INDEX CONCURRENTLY uq_lease_transactions_tenant_number;
--   DELETE FROM flyway_schema_history WHERE version = '1551';
-- The columns may stay: without the key nothing reads them, and they say which invoices repeat.

ALTER TABLE reca_invoices ADD COLUMN IF NOT EXISTS number_repeated BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE pay_fee_notes ADD COLUMN IF NOT EXISTS number_repeated BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE lp_invoices ADD COLUMN IF NOT EXISTS number_repeated BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE insbrok_commission_invoices ADD COLUMN IF NOT EXISTS number_repeated BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE lease_transactions ADD COLUMN IF NOT EXISTS number_repeated BOOLEAN NOT NULL DEFAULT FALSE;

DO $$
DECLARE k text; n bigint; t text;
BEGIN
    -- A build that was interrupted leaves an unusable index behind. Only such a one is dropped.
    FOR k IN SELECT i.indexrelid::regclass::text FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid WHERE NOT i.indisvalid AND c.relnamespace = 'public'::regnamespace AND c.relname IN (
             'uq_reca_invoices_tenant_number',
             'uq_pay_fee_notes_tenant_number',
             'uq_lp_invoices_tenant_number',
             'uq_insbrok_commission_invoices_tenant_number',
             'uq_lease_transactions_tenant_number')
    LOOP EXECUTE 'DROP INDEX ' || k; END LOOP;
    FOREACH t IN ARRAY ARRAY['reca_invoices', 'pay_fee_notes', 'lp_invoices', 'insbrok_commission_invoices', 'lease_transactions']
    LOOP
        EXECUTE format('UPDATE %I i SET number_repeated = TRUE FROM (SELECT id, row_number() OVER (PARTITION BY tenant_id, invoice_number ORDER BY created_at, id) AS place FROM %I WHERE invoice_number IS NOT NULL) p '
                       'WHERE p.id = i.id AND p.place > 1 AND NOT i.number_repeated', t, t);
        GET DIAGNOSTICS n = ROW_COUNT;
        IF n > 0 THEN RAISE NOTICE '%: % invoices carry a number that an earlier one has', t, n; END IF;
    END LOOP;
END $$;

CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_reca_invoices_tenant_number ON reca_invoices (tenant_id, invoice_number) WHERE NOT number_repeated;
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_pay_fee_notes_tenant_number ON pay_fee_notes (tenant_id, invoice_number) WHERE NOT number_repeated;
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_lp_invoices_tenant_number ON lp_invoices (tenant_id, invoice_number) WHERE NOT number_repeated;
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_insbrok_commission_invoices_tenant_number ON insbrok_commission_invoices (tenant_id, invoice_number) WHERE NOT number_repeated;
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_lease_transactions_tenant_number ON lease_transactions (tenant_id, invoice_number) WHERE NOT number_repeated;

COMMENT ON COLUMN reca_invoices.number_repeated IS 'An earlier invoice of the company has this number. Left out of the unique key until a tax adviser has decided';
COMMENT ON COLUMN pay_fee_notes.number_repeated IS 'An earlier invoice of the company has this number. Left out of the unique key until a tax adviser has decided';
COMMENT ON COLUMN lp_invoices.number_repeated IS 'An earlier invoice of the company has this number. Left out of the unique key until a tax adviser has decided';
COMMENT ON COLUMN insbrok_commission_invoices.number_repeated IS 'An earlier invoice of the company has this number. Left out of the unique key until a tax adviser has decided';
COMMENT ON COLUMN lease_transactions.number_repeated IS 'An earlier invoice of the company has this number. Left out of the unique key until a tax adviser has decided';
