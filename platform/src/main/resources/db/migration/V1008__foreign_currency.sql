-- A document priced in a foreign currency. Every stored amount (lines, totals, payments) stays in rand, so ledgers and reports are unchanged;
-- the foreign price and the exchange rate used are kept so the document can be shown and sent in the customer's currency.
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS foreign_currency VARCHAR(3);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS exchange_rate NUMERIC(14,6);
ALTER TABLE quotes   ADD COLUMN IF NOT EXISTS foreign_currency VARCHAR(3);
ALTER TABLE quotes   ADD COLUMN IF NOT EXISTS exchange_rate NUMERIC(14,6);
ALTER TABLE invoice_line_items ADD COLUMN IF NOT EXISTS foreign_unit_price NUMERIC(15,2);
ALTER TABLE quote_line_items   ADD COLUMN IF NOT EXISTS foreign_unit_price NUMERIC(15,2);

-- The rate last used for each currency, offered when the next document in that currency is written.
CREATE TABLE inv_currency_rate (
    tenant_id  UUID          NOT NULL,
    currency   VARCHAR(3)    NOT NULL,
    rate       NUMERIC(14,6) NOT NULL,
    updated_at TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT pk_inv_currency_rate PRIMARY KEY (tenant_id, currency)
);
