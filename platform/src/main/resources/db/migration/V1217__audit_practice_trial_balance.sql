-- Audit Practice: trial balance snapshots. A snapshot is what the client gave the firm on a date; it is never edited. A corrected trial balance is a new snapshot.
-- This is not a general ledger: balances are kept only as imported snapshots. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_tb_snapshots (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    seq           INT NOT NULL,
    label         VARCHAR(200) NOT NULL,
    kind          VARCHAR(8) NOT NULL CHECK (kind IN ('CURRENT', 'PRIOR')),
    period_end    DATE NOT NULL,
    source_note   TEXT,
    total_debit   NUMERIC(18, 2) NOT NULL,
    total_credit  NUMERIC(18, 2) NOT NULL,
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_tb_seq ON ap_tb_snapshots (engagement_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_tb_engagement ON ap_tb_snapshots (tenant_id, engagement_id, kind);

CREATE TABLE IF NOT EXISTS ap_tb_lines (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    snapshot_id  UUID NOT NULL REFERENCES ap_tb_snapshots (id),
    seq          INT NOT NULL,
    account_code VARCHAR(40) NOT NULL,
    account_name VARCHAR(200) NOT NULL,
    debit        NUMERIC(18, 2) NOT NULL DEFAULT 0,
    credit       NUMERIC(18, 2) NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_tb_line_seq ON ap_tb_lines (snapshot_id, seq);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_tb_line_code ON ap_tb_lines (snapshot_id, lower(account_code));

-- Snapshots and their lines never change after they are saved. Lines are written in the same transaction as the snapshot.
CREATE OR REPLACE FUNCTION ap_tb_is_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A trial balance snapshot cannot be changed or deleted; import a new one';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_tb_snapshot_fixed ON ap_tb_snapshots;
CREATE TRIGGER trg_ap_tb_snapshot_fixed BEFORE UPDATE OR DELETE ON ap_tb_snapshots FOR EACH ROW EXECUTE FUNCTION ap_tb_is_fixed();
DROP TRIGGER IF EXISTS trg_ap_tb_line_fixed ON ap_tb_lines;
CREATE TRIGGER trg_ap_tb_line_fixed BEFORE UPDATE OR DELETE ON ap_tb_lines FOR EACH ROW EXECUTE FUNCTION ap_tb_is_fixed();
