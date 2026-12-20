-- INS-11: spread a premium paid in advance over the months it covers (prepayment). Off until an administrator chooses a prepaid account.
ALTER TABLE ins_settings ADD COLUMN IF NOT EXISTS spread_premiums   BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE ins_settings ADD COLUMN IF NOT EXISTS prepaid_account_id UUID;       -- the Accounts asset account that holds what is paid in advance

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ins_settings_spread') THEN
        ALTER TABLE ins_settings ADD CONSTRAINT ck_ins_settings_spread CHECK (NOT spread_premiums OR (post_to_accounts AND prepaid_account_id IS NOT NULL));
    END IF;
END $$;

-- One row per month of a prepaid premium: the part to move from the prepaid account to expense.
CREATE TABLE IF NOT EXISTS ins_premium_releases (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL,
    instalment_id  UUID NOT NULL REFERENCES ins_premium_instalments (id) ON DELETE CASCADE,
    release_month  DATE NOT NULL,                  -- first day of the month the cost belongs to
    release_date   DATE NOT NULL,                  -- the date the journal is made (month end, or the payment date if later)
    amount         NUMERIC(12,2) NOT NULL,
    status         VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    journal_number VARCHAR(50),
    note           VARCHAR(500),
    posted_at      TIMESTAMPTZ,
    CONSTRAINT ck_ins_release_status CHECK (status IN ('PENDING', 'POSTED', 'FAILED')),
    CONSTRAINT ck_ins_release_amount CHECK (amount > 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ins_release_month ON ins_premium_releases (instalment_id, release_month);
CREATE INDEX IF NOT EXISTS idx_ins_release_due ON ins_premium_releases (status, release_date);
