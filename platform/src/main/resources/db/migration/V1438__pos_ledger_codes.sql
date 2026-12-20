-- POS-6: optional ledger account codes. Blank = the old behaviour (everything goes to the cash/clearing account, nothing for paid-outs or drops).
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS gl_card_account_code     VARCHAR(20);
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS gl_eft_account_code      VARCHAR(20);
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS gl_paid_out_account_code VARCHAR(20);
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS gl_drop_account_code     VARCHAR(20);
