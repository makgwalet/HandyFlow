-- V1265: which draft invoice was raised for an approved change order (audit D1), so it cannot be invoiced twice.
ALTER TABLE change_orders ADD COLUMN IF NOT EXISTS invoice_id     UUID;
ALTER TABLE change_orders ADD COLUMN IF NOT EXISTS invoice_number VARCHAR(40);
ALTER TABLE change_orders ADD COLUMN IF NOT EXISTS invoiced_at    TIMESTAMPTZ;
