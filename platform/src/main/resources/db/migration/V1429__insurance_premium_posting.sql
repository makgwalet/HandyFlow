-- INS-9: post premium payments to Accounts. Off until an administrator picks the accounts.
ALTER TABLE ins_settings ADD COLUMN IF NOT EXISTS post_to_accounts  BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE ins_settings ADD COLUMN IF NOT EXISTS expense_account_id UUID;   -- the Accounts expense account premiums are charged to
ALTER TABLE ins_settings ADD COLUMN IF NOT EXISTS bank_account_id    UUID;   -- the Accounts bank account they are paid from

ALTER TABLE ins_premium_instalments ADD COLUMN IF NOT EXISTS posting_status VARCHAR(10);   -- null = never tried | POSTED | WAITING (journal not posted yet) | FAILED
ALTER TABLE ins_premium_instalments ADD COLUMN IF NOT EXISTS journal_number VARCHAR(50);
ALTER TABLE ins_premium_instalments ADD COLUMN IF NOT EXISTS posting_note   VARCHAR(500);

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ins_instalment_posting') THEN
        ALTER TABLE ins_premium_instalments ADD CONSTRAINT ck_ins_instalment_posting CHECK (posting_status IS NULL OR posting_status IN ('POSTED', 'WAITING', 'FAILED'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ins_settings_posting') THEN
        ALTER TABLE ins_settings ADD CONSTRAINT ck_ins_settings_posting CHECK (NOT post_to_accounts OR (expense_account_id IS NOT NULL AND bank_account_id IS NOT NULL));
    END IF;
END $$;
