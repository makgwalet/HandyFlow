-- A supplier's bill number is unique for that supplier in the company, ignoring capitals and spaces. Two suppliers may both send an invoice 1001, and a cancelled bill
-- no longer keeps its number. The supplier is the name on the bill, the same way supplier bank details, credit notes and statements find it.
--
-- Run docs/ap/AP_CHECKS_BEFORE_V1549.sql first. If a company has the same number twice for one supplier (INV-1 and inv 1), this file stops with the list and changes nothing.
-- It runs outside a transaction, so that the index is built without locking the table, and is safe to run again after an interruption.
--
-- Way back (stops with an error, and changes nothing, once two suppliers share a number: then keep the new key):
--   ALTER TABLE ap_bills ADD CONSTRAINT uq_ap_bills_number UNIQUE (tenant_id, bill_number);
--   DROP INDEX CONCURRENTLY uq_ap_bills_supplier_number;
--   DELETE FROM flyway_schema_history WHERE version = '1549';

DO $$
DECLARE twice text;
BEGIN
    SELECT string_agg(line, E'\n') INTO twice FROM (
        SELECT 'company ' || tenant_id || ', ' || min(supplier_name) || ': ' || string_agg(bill_number || ' (' || status || ')', ', ') AS line
          FROM ap_bills WHERE status <> 'CANCELLED' AND deleted_at IS NULL
         GROUP BY tenant_id, lower(replace(supplier_name, ' ', '')), lower(replace(bill_number, ' ', '')) HAVING count(*) > 1 LIMIT 20) d;
    IF twice IS NOT NULL THEN
        RAISE EXCEPTION E'Some bills have the same number for the same supplier. Change or cancel one of each, then start again:\n%', twice;
    END IF;
    -- A build that was interrupted leaves an unusable index behind. Only such a one is dropped.
    IF EXISTS (SELECT 1 FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid WHERE NOT i.indisvalid AND c.relname = 'uq_ap_bills_supplier_number' AND c.relnamespace = 'public'::regnamespace) THEN
        DROP INDEX uq_ap_bills_supplier_number;
    END IF;
END $$;

CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_ap_bills_supplier_number
    ON ap_bills (tenant_id, lower(replace(supplier_name, ' ', '')), lower(replace(bill_number, ' ', ''))) WHERE status <> 'CANCELLED' AND deleted_at IS NULL;

-- The old key belongs to a constraint, so it cannot go without a lock. It is held for a moment only; when the table is busy the wait is given up after 2 seconds and tried again.
DO $$
BEGIN
    PERFORM set_config('lock_timeout', '2s', true);
    FOR attempt IN 1..30 LOOP
        BEGIN
            ALTER TABLE ap_bills DROP CONSTRAINT IF EXISTS uq_ap_bills_number;
            EXIT;
        EXCEPTION WHEN lock_not_available THEN
            IF attempt = 30 THEN RAISE; END IF;
            PERFORM pg_sleep(1);
        END;
    END LOOP;
END $$;
