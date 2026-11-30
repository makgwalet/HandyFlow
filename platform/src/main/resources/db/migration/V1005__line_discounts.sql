-- A percentage discount on a line. The line total is quantity x unit price less the discount; VAT is worked out on the discounted amount.
ALTER TABLE invoice_line_items ADD COLUMN IF NOT EXISTS discount_percent NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE quote_line_items   ADD COLUMN IF NOT EXISTS discount_percent NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE invoice_line_items ADD CONSTRAINT chk_invoice_line_discount CHECK (discount_percent >= 0 AND discount_percent <= 100);
ALTER TABLE quote_line_items   ADD CONSTRAINT chk_quote_line_discount   CHECK (discount_percent >= 0 AND discount_percent <= 100);
