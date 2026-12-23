-- Pallets received (0965). A shipment can carry the number of pallets that arrived, so a per-pallet activity price has something to count.
-- Nothing is charged by this: a client needs the activity billing switch on and a PALLET_RECEIVED price in force first. Safe to run twice.

ALTER TABLE whse_inbound_shipments ADD COLUMN IF NOT EXISTS pallets_received INTEGER;
ALTER TABLE whse_inbound_shipments ADD COLUMN IF NOT EXISTS pallets_recorded_by UUID;
ALTER TABLE whse_inbound_shipments ADD COLUMN IF NOT EXISTS pallets_recorded_at TIMESTAMPTZ;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_whse_inbound_pallets') THEN
        ALTER TABLE whse_inbound_shipments ADD CONSTRAINT chk_whse_inbound_pallets
            CHECK (pallets_received IS NULL OR (pallets_received >= 0 AND pallets_received <= 9999));
    END IF;
END $$;

-- PALLET_RECEIVED becomes an event a price can be set for and a charge can be written for. The event checks were created inline, so find them by
-- what they test and replace them with a named one that includes the new event.
DO $$
DECLARE c record;
BEGIN
    FOR c IN SELECT con.conname, rel.relname FROM pg_constraint con JOIN pg_class rel ON rel.oid = con.conrelid
              WHERE con.contype = 'c' AND rel.relname IN ('whse_activity_rates', 'whse_activity_accruals')
                AND pg_get_constraintdef(con.oid) LIKE '%event_type%' AND pg_get_constraintdef(con.oid) LIKE '%CARTON_PACKED%'
                AND pg_get_constraintdef(con.oid) NOT LIKE '%PALLET_RECEIVED%'
    LOOP
        EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', c.relname, c.conname);
    END LOOP;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_whse_activity_rate_event') THEN
        ALTER TABLE whse_activity_rates ADD CONSTRAINT chk_whse_activity_rate_event
            CHECK (event_type IN ('RECEIPT', 'PALLET_RECEIVED', 'ORDER', 'ORDER_LINE', 'UNIT_PICKED', 'CARTON_PACKED'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_whse_activity_accrual_event') THEN
        ALTER TABLE whse_activity_accruals ADD CONSTRAINT chk_whse_activity_accrual_event
            CHECK (event_type IN ('RECEIPT', 'PALLET_RECEIVED', 'ORDER', 'ORDER_LINE', 'UNIT_PICKED', 'CARTON_PACKED', 'MANUAL'));
    END IF;
END $$;
