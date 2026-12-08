-- Fuel: per-company switch for handing approved supplier invoices to Accounts Payable. On unless the company turns it off.
ALTER TABLE fuel_settings ADD COLUMN send_invoices_to_ap BOOLEAN NOT NULL DEFAULT TRUE;
