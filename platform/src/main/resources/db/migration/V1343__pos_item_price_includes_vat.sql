-- T2b step 1: marks a sold line whose unit price was a VAT-inclusive shelf price. False on every existing line and until the
-- inclusive-pricing setting exists. Refunds read it so they take the stored amounts back instead of recomputing from a rounded price.
ALTER TABLE pos_transaction_items ADD COLUMN IF NOT EXISTS price_includes_vat BOOLEAN NOT NULL DEFAULT FALSE;
