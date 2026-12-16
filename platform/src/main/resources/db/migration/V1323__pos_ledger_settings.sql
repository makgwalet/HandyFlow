-- POS hardening, phase 1A-10 (audit F-06). Re-runnable. Defaults reproduce the codes used before; netting is off.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS gl_cash_account_code    VARCHAR(20) NOT NULL DEFAULT '1010';
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS gl_revenue_account_code VARCHAR(20) NOT NULL DEFAULT '4000';
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS gl_vat_account_code     VARCHAR(20) NOT NULL DEFAULT '2100';
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS net_refunds_in_ledger   BOOLEAN     NOT NULL DEFAULT FALSE;
