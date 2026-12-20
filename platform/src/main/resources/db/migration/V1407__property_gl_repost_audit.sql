-- PR-17: the Property GL audit (dry run). It reads and compares only; nothing here changes a journal.
CREATE TABLE IF NOT EXISTS property_gl_repost_runs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID         NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRY_RUN',   -- DRY_RUN, RANGE_CONFIRMED, SUPERSEDED
    checked         INTEGER      NOT NULL DEFAULT 0,           -- transactions compared
    matching        INTEGER      NOT NULL DEFAULT 0,
    differing       INTEGER      NOT NULL DEFAULT 0,
    missing         INTEGER      NOT NULL DEFAULT 0,
    duplicates      INTEGER      NOT NULL DEFAULT 0,
    orphans         INTEGER      NOT NULL DEFAULT 0,
    earliest_date   DATE,
    latest_date     DATE,
    original_debit  NUMERIC(15,2) NOT NULL DEFAULT 0,
    proposed_debit  NUMERIC(15,2) NOT NULL DEFAULT 0,
    account_effect  TEXT,                                       -- JSON: net movement per account, original and proposed
    codes_used      TEXT,                                       -- the account codes the "proposed" side used
    created_by      UUID,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    confirmed_from  DATE,
    confirmed_to    DATE,
    confirmed_by    UUID,
    confirmed_at    TIMESTAMPTZ,
    confirm_note    TEXT,
    CONSTRAINT chk_gl_run_status CHECK (status IN ('DRY_RUN','RANGE_CONFIRMED','SUPERSEDED'))
);
CREATE INDEX IF NOT EXISTS idx_gl_runs_tenant ON property_gl_repost_runs (tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS property_gl_repost_items (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id        UUID         NOT NULL REFERENCES property_gl_repost_runs(id) ON DELETE CASCADE,
    tenant_id     UUID         NOT NULL,
    tx_id         UUID,
    tx_type       VARCHAR(10),
    charge_type   VARCHAR(20),
    tx_date       DATE,
    lease_id      UUID,
    source_key    VARCHAR(200) NOT NULL,
    issue         VARCHAR(20)  NOT NULL,                        -- DIFFERENT, MISSING, DUPLICATE, ORPHAN
    journal_id    UUID,
    entry_number  VARCHAR(20),
    entry_status  VARCHAR(20),
    original      TEXT,                                         -- "1100 Dr 1150.00; 4100 Cr 1000.00; ..."
    proposed      TEXT,
    amount        NUMERIC(15,2),
    CONSTRAINT chk_gl_item_issue CHECK (issue IN ('DIFFERENT','MISSING','DUPLICATE','ORPHAN'))
);
CREATE INDEX IF NOT EXISTS idx_gl_items_run ON property_gl_repost_items (run_id, tx_date);
