-- Booking agency: invoice and booking numbers become one running number for the whole agency (not one per client), and are made unique.
-- Where the old per-client numbering produced the same number twice, the later copies get a suffix (-2, -3) so nothing is lost.
UPDATE booka_invoices i SET invoice_number = left(i.invoice_number, 27) || '-' || d.rn
FROM (SELECT id, row_number() OVER (PARTITION BY tenant_id, invoice_number ORDER BY created_at, id) rn FROM booka_invoices) d
WHERE i.id = d.id AND d.rn > 1;

UPDATE booka_bookings b SET booking_number = left(b.booking_number, 27) || '-' || d.rn
FROM (SELECT id, row_number() OVER (PARTITION BY tenant_id, booking_number ORDER BY created_at, id) rn FROM booka_bookings) d
WHERE b.id = d.id AND d.rn > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uq_booka_invoice_number ON booka_invoices (tenant_id, invoice_number);
CREATE UNIQUE INDEX IF NOT EXISTS uq_booka_booking_number ON booka_bookings (tenant_id, booking_number);

-- The new agency-wide counters carry on after the highest number already used.
INSERT INTO tenant_number_sequences (tenant_id, sequence_name, last_value, updated_at)
SELECT tenant_id, 'BOOKINGAGENCY_INVOICE',
       MAX(COALESCE(NULLIF(regexp_replace(split_part(invoice_number, '-', 1), '\D', '', 'g'), ''), '0')::BIGINT), now()
FROM booka_invoices GROUP BY tenant_id
ON CONFLICT (tenant_id, sequence_name) DO UPDATE SET last_value = GREATEST(tenant_number_sequences.last_value, EXCLUDED.last_value), updated_at = now();

INSERT INTO tenant_number_sequences (tenant_id, sequence_name, last_value, updated_at)
SELECT tenant_id, 'BOOKINGAGENCY_BOOKING',
       MAX(COALESCE(NULLIF(regexp_replace(split_part(booking_number, '-', 1), '\D', '', 'g'), ''), '0')::BIGINT), now()
FROM booka_bookings GROUP BY tenant_id
ON CONFLICT (tenant_id, sequence_name) DO UPDATE SET last_value = GREATEST(tenant_number_sequences.last_value, EXCLUDED.last_value), updated_at = now();

-- Tenant filters used by every staff query.
CREATE INDEX IF NOT EXISTS idx_booka_resources_tenant ON booka_resources (tenant_id);
CREATE INDEX IF NOT EXISTS idx_booka_offerings_tenant ON booka_offerings (tenant_id);
CREATE INDEX IF NOT EXISTS idx_booka_bookings_tenant ON booka_bookings (tenant_id);
CREATE INDEX IF NOT EXISTS idx_booka_invoices_tenant ON booka_invoices (tenant_id);
