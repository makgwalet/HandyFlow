-- G0: lets a business refuse the VOUCHER tender (it is not checked against any voucher). Off by default.
ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS restrict_voucher_tender BOOLEAN NOT NULL DEFAULT FALSE;
