-- A1: optionally refuse a sale on account that has no customer, or whose customer is blocked. Off by default.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS require_customer_for_account BOOLEAN NOT NULL DEFAULT FALSE;
