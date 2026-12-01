-- Creative proof and deliverable files move out of PostgreSQL (they were base64 text in file_url) into the platform file store.
-- Old rows keep their base64 in file_url and stay readable: a row with no storage_key is read from file_url.
ALTER TABLE cre_proofs
    ADD COLUMN IF NOT EXISTS storage_key   TEXT,
    ADD COLUMN IF NOT EXISTS thumbnail_key TEXT,
    ADD COLUMN IF NOT EXISTS checksum      VARCHAR(64),
    ADD COLUMN IF NOT EXISTS file_size     BIGINT;

ALTER TABLE cre_deliverables
    ADD COLUMN IF NOT EXISTS storage_key TEXT,
    ADD COLUMN IF NOT EXISTS checksum    VARCHAR(64);
ALTER TABLE cre_deliverables ALTER COLUMN file_url DROP NOT NULL;
