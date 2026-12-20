-- SC-1: a part-received purchase order can be closed short (status CLOSED).
-- The original status list was an unnamed column check, so find it by what it checks rather than by name.
DO $$
DECLARE c RECORD;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint
              WHERE conrelid = 'sc_purchase_orders'::regclass AND contype = 'c'
                AND pg_get_constraintdef(oid) LIKE '%PARTIALLY_RECEIVED%'
    LOOP
        EXECUTE format('ALTER TABLE sc_purchase_orders DROP CONSTRAINT %I', c.conname);
    END LOOP;
END $$;

ALTER TABLE sc_purchase_orders ADD CONSTRAINT ck_sc_purchase_orders_status CHECK (status IN (
    'DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'SENT', 'ACKNOWLEDGED',
    'PARTIALLY_RECEIVED', 'FULLY_RECEIVED', 'INVOICED', 'CLOSED', 'CANCELLED'));
