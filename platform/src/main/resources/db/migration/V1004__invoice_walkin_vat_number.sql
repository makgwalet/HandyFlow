-- A walk-in customer's VAT number, printed on the invoice. It can be added after the invoice is issued.
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS walkin_client_vat_number VARCHAR(20);
