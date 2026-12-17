-- T2b: prices entered at the till are VAT-inclusive shelf prices. Off by default for every business.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS prices_include_vat BOOLEAN NOT NULL DEFAULT FALSE;
