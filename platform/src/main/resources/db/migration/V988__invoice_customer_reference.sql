-- V988: the customer's own reference (their purchase order number) on an invoice, printed as "Your reference".
-- Many companies will not pay an invoice that does not quote their PO.
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS customer_reference VARCHAR(100);
