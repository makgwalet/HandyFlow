-- A creative job can carry the quote raised for it (a draft quote in Invoicing) and the scope the quote promises.
ALTER TABLE cre_jobs
    ADD COLUMN IF NOT EXISTS quote_id           UUID,
    ADD COLUMN IF NOT EXISTS quote_number       VARCHAR(50),
    ADD COLUMN IF NOT EXISTS inclusions         TEXT,
    ADD COLUMN IF NOT EXISTS exclusions         TEXT,
    ADD COLUMN IF NOT EXISTS included_revisions INT;
