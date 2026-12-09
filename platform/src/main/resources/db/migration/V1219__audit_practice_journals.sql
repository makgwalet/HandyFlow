-- Audit Practice: journal listings for journal entry testing. A listing is what the client supplied; it is never edited, and it is not a ledger.
-- Entries picked by the firm's criteria become a sample (existing table). Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_journal_imports (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    seq           INT NOT NULL,
    label         VARCHAR(200) NOT NULL,
    source_note   TEXT,
    line_count    INT NOT NULL,
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_journal_seq ON ap_journal_imports (engagement_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_journal_engagement ON ap_journal_imports (tenant_id, engagement_id);

CREATE TABLE IF NOT EXISTS ap_journal_lines (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    import_id    UUID NOT NULL REFERENCES ap_journal_imports (id),
    seq          INT NOT NULL,
    entry_no     VARCHAR(60) NOT NULL,
    posted_on    DATE NOT NULL,
    account_code VARCHAR(40) NOT NULL,
    description  VARCHAR(500),
    debit        NUMERIC(18, 2) NOT NULL DEFAULT 0 CHECK (debit >= 0),
    credit       NUMERIC(18, 2) NOT NULL DEFAULT 0 CHECK (credit >= 0),
    posted_by    VARCHAR(100)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_journal_line_seq ON ap_journal_lines (import_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_journal_line_entry ON ap_journal_lines (import_id, entry_no);

CREATE OR REPLACE FUNCTION ap_journal_is_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A journal listing cannot be changed or deleted; import a new one';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_journal_import_fixed ON ap_journal_imports;
CREATE TRIGGER trg_ap_journal_import_fixed BEFORE UPDATE OR DELETE ON ap_journal_imports FOR EACH ROW EXECUTE FUNCTION ap_journal_is_fixed();
DROP TRIGGER IF EXISTS trg_ap_journal_line_fixed ON ap_journal_lines;
CREATE TRIGGER trg_ap_journal_line_fixed BEFORE UPDATE OR DELETE ON ap_journal_lines FOR EACH ROW EXECUTE FUNCTION ap_journal_is_fixed();
