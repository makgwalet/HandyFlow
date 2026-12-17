-- L2: the points ledger and the earn rate. Re-runnable. No earning happens until the owner turns loyalty on AND sets an earn rate (no default).
ALTER TABLE pos_loyalty_settings ADD COLUMN IF NOT EXISTS earn_rate NUMERIC(10,4);
ALTER TABLE pos_loyalty_settings DROP CONSTRAINT IF EXISTS ck_pos_loyalty_earn_rate;
ALTER TABLE pos_loyalty_settings ADD CONSTRAINT ck_pos_loyalty_earn_rate CHECK (earn_rate IS NULL OR (earn_rate > 0 AND earn_rate <= 1000));

CREATE TABLE IF NOT EXISTS pos_loyalty_entries (
    id               UUID         NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID         NOT NULL,
    member_id        UUID         NOT NULL REFERENCES pos_loyalty_members(id),
    entry_type       VARCHAR(10)  NOT NULL,
    points           BIGINT       NOT NULL,
    reference_id     UUID,
    reason           VARCHAR(200),
    created_by       UUID,
    created_by_name  VARCHAR(255),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    idempotency_key  VARCHAR(120) NOT NULL,
    CONSTRAINT uq_pos_loyalty_entries_key UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT ck_pos_loyalty_entries_type CHECK (entry_type IN ('EARN', 'REDEEM', 'REVERSE', 'EXPIRE', 'ADJUST', 'BONUS')),
    CONSTRAINT ck_pos_loyalty_entries_sign CHECK (
        (entry_type IN ('EARN', 'BONUS') AND points > 0) OR
        (entry_type IN ('REDEEM', 'REVERSE', 'EXPIRE') AND points < 0) OR
        (entry_type = 'ADJUST' AND points <> 0)),
    CONSTRAINT ck_pos_loyalty_entries_adjust CHECK (entry_type <> 'ADJUST' OR (reason IS NOT NULL AND btrim(reason) <> ''))
);
CREATE INDEX IF NOT EXISTS ix_pos_loyalty_entries_member ON pos_loyalty_entries (member_id, created_at);
CREATE INDEX IF NOT EXISTS ix_pos_loyalty_entries_ref    ON pos_loyalty_entries (tenant_id, reference_id) WHERE reference_id IS NOT NULL;

CREATE OR REPLACE FUNCTION pos_loyalty_entries_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'pos_loyalty_entries is append-only';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_pos_loyalty_entries_append_only ON pos_loyalty_entries;
CREATE TRIGGER trg_pos_loyalty_entries_append_only BEFORE UPDATE OR DELETE ON pos_loyalty_entries
    FOR EACH ROW EXECUTE FUNCTION pos_loyalty_entries_append_only();
