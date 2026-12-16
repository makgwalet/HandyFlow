-- POS phase 1B-2a. Re-runnable. Adds tills and the multi_till setting. Nothing here changes how sales find a session:
-- every existing session keeps till_id NULL and the existing one-open-session-per-tenant index stays as it is.
CREATE TABLE IF NOT EXISTS pos_tills (
    id          UUID        PRIMARY KEY,
    tenant_id   UUID        NOT NULL,
    code        VARCHAR(20) NOT NULL,
    name        VARCHAR(100) NOT NULL,
    active      BOOLEAN     NOT NULL DEFAULT TRUE,
    version     BIGINT      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_tills_tenant_code ON pos_tills (tenant_id, code);
CREATE INDEX IF NOT EXISTS ix_pos_tills_tenant ON pos_tills (tenant_id);

ALTER TABLE pos_cash_sessions ADD COLUMN IF NOT EXISTS till_id UUID;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_pos_sessions_till') THEN
        ALTER TABLE pos_cash_sessions ADD CONSTRAINT fk_pos_sessions_till FOREIGN KEY (till_id) REFERENCES pos_tills (id);
    END IF;
END $$;
-- One open session per till. Harmless today: no session has a till yet. The per-tenant index is swapped in 1B-2b.
CREATE UNIQUE INDEX IF NOT EXISTS uq_pos_sessions_one_open_per_till
    ON pos_cash_sessions (tenant_id, till_id) WHERE status = 'OPEN' AND till_id IS NOT NULL;

ALTER TABLE pos_settings ADD COLUMN IF NOT EXISTS multi_till BOOLEAN NOT NULL DEFAULT FALSE;
