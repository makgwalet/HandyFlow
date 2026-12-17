-- T1: optionally follow the company VAT setting (registered or not, standard rate on the day) at the till. Off by default.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS use_company_vat BOOLEAN NOT NULL DEFAULT FALSE;
