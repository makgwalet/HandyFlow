-- V1542: a company's own numbers are unique inside the company, not on the whole platform. Every company starts at WO-00001, so the second
-- Facilities Management customer could not create a work order. No number that was already given changes.
--
-- The new keys are built first and without a lock on the tables; the old ones go only when all five new ones are there.
-- This file runs outside a transaction, and is safe to run again after an interruption.
--
-- ROLLBACK (stops with an error, and changes nothing, once two companies share a number: then keep the new keys):
--   CREATE UNIQUE INDEX CONCURRENTLY uq_fm_wo_number ON fm_work_orders (work_order_number);
--   CREATE UNIQUE INDEX CONCURRENTLY uq_fm_invoices_number ON fm_invoices (invoice_number);
--   CREATE UNIQUE INDEX CONCURRENTLY uq_fm_credit_notes_number ON fm_credit_notes (credit_note_number);
--   CREATE UNIQUE INDEX CONCURRENTLY facility_work_orders_work_order_number_key ON facility_work_orders (work_order_number);
--   CREATE UNIQUE INDEX CONCURRENTLY uq_bk_invoices_number ON bk_invoices (invoice_number);
--   DROP INDEX CONCURRENTLY uq_fm_work_orders_tenant_number, and so on for the other four new keys, one statement each;
--   DELETE FROM flyway_schema_history WHERE version = '1542';

-- A build that was interrupted leaves an unusable index behind. Only such a one is dropped.
DO $$
DECLARE k text;
BEGIN
    FOR k IN SELECT i.indexrelid::regclass::text FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
             WHERE NOT i.indisvalid AND c.relnamespace = 'public'::regnamespace AND c.relname IN ('uq_fm_work_orders_tenant_number', 'uq_fm_invoices_tenant_number',
                   'uq_fm_credit_notes_tenant_number', 'uq_facility_work_orders_tenant_number', 'uq_bk_invoices_tenant_number')
    LOOP EXECUTE 'DROP INDEX ' || k; END LOOP;
END $$;

CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_fm_work_orders_tenant_number ON fm_work_orders (tenant_id, work_order_number);
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_fm_invoices_tenant_number ON fm_invoices (tenant_id, invoice_number);
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_fm_credit_notes_tenant_number ON fm_credit_notes (tenant_id, credit_note_number);
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_facility_work_orders_tenant_number ON facility_work_orders (tenant_id, work_order_number);
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_bk_invoices_tenant_number ON bk_invoices (tenant_id, invoice_number);

DROP INDEX CONCURRENTLY IF EXISTS uq_fm_wo_number;
DROP INDEX CONCURRENTLY IF EXISTS uq_fm_invoices_number;
DROP INDEX CONCURRENTLY IF EXISTS uq_bk_invoices_number;

-- These two belong to a constraint, so they cannot be dropped without a lock. It is held for a moment only. When the table is busy the
-- wait is given up after 2 seconds and tried again, so that writers queue behind it for 2 seconds at most.
DO $$
BEGIN
    PERFORM set_config('lock_timeout', '2s', true);
    FOR attempt IN 1..30 LOOP
        BEGIN
            ALTER TABLE fm_credit_notes DROP CONSTRAINT IF EXISTS uq_fm_credit_notes_number;
            DROP INDEX IF EXISTS uq_fm_credit_notes_number;   -- after a rollback it is a plain index
            EXIT;
        EXCEPTION WHEN lock_not_available THEN
            IF attempt = 30 THEN RAISE; END IF;
            PERFORM pg_sleep(1);
        END;
    END LOOP;
END $$;

DO $$
BEGIN
    PERFORM set_config('lock_timeout', '2s', true);
    FOR attempt IN 1..30 LOOP
        BEGIN
            ALTER TABLE facility_work_orders DROP CONSTRAINT IF EXISTS facility_work_orders_work_order_number_key;
            DROP INDEX IF EXISTS facility_work_orders_work_order_number_key;   -- after a rollback it is a plain index
            EXIT;
        EXCEPTION WHEN lock_not_available THEN
            IF attempt = 30 THEN RAISE; END IF;
            PERFORM pg_sleep(1);
        END;
    END LOOP;
END $$;
