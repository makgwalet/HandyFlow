-- Booking Agency hybrid billing: a retainer that includes some bookings, a fee for each booking above that, and invoice lines.
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS included_bookings integer;
ALTER TABLE booka_agency_clients ADD COLUMN IF NOT EXISTS extra_booking_fee numeric(15,2);

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_booka_agency_clients_billing') THEN
        ALTER TABLE booka_agency_clients ADD CONSTRAINT chk_booka_agency_clients_billing
            CHECK ((included_bookings IS NULL OR included_bookings >= 0) AND (extra_booking_fee IS NULL OR extra_booking_fee >= 0)) NOT VALID;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS booka_invoice_lines (
    id          uuid PRIMARY KEY,
    tenant_id   uuid NOT NULL,
    invoice_id  uuid NOT NULL REFERENCES booka_invoices (id) ON DELETE CASCADE,
    line_no     integer NOT NULL,
    description varchar(300) NOT NULL,
    unit        varchar(20) NOT NULL DEFAULT 'each',
    quantity    numeric(12,2) NOT NULL CHECK (quantity > 0),
    unit_price  numeric(15,2) NOT NULL,
    amount      numeric(15,2) NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_booka_invoice_lines UNIQUE (invoice_id, line_no)
);
CREATE INDEX IF NOT EXISTS idx_booka_invoice_lines_tenant ON booka_invoice_lines (tenant_id);

-- Invoices from before this change get one line each, so every invoice has lines.
INSERT INTO booka_invoice_lines (id, tenant_id, invoice_id, line_no, description, unit, quantity, unit_price, amount)
SELECT gen_random_uuid(), i.tenant_id, i.id, 1, left(i.description, 300), 'month', 1, i.subtotal, i.subtotal
FROM booka_invoices i
WHERE NOT EXISTS (SELECT 1 FROM booka_invoice_lines l WHERE l.invoice_id = i.id);
