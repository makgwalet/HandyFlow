-- Audit Practice: the register of misstatements found on an engagement, what management said, and whether each was corrected.
-- Amounts are what would change if the item were corrected (signed). Every status change leaves a history row that cannot be changed. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_misstatements (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    engagement_id    UUID NOT NULL REFERENCES ap_engagements (id),
    seq              INT NOT NULL,
    description      TEXT NOT NULL CHECK (btrim(description) <> ''),
    kind             VARCHAR(10) NOT NULL CHECK (kind IN ('FACTUAL', 'JUDGMENTAL', 'PROJECTED')),
    caption          VARCHAR(200),
    account_code     VARCHAR(40),
    profit_effect    NUMERIC(16, 2) NOT NULL DEFAULT 0,
    net_assets_effect NUMERIC(16, 2) NOT NULL DEFAULT 0,
    sample_id        UUID REFERENCES ap_samples (id) ON DELETE SET NULL,
    status           VARCHAR(10) NOT NULL DEFAULT 'IDENTIFIED' CHECK (status IN ('IDENTIFIED', 'ADJUSTED', 'UNADJUSTED')),
    response         TEXT,
    created_by       UUID NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_by      UUID,
    resolved_at      TIMESTAMPTZ,
    CONSTRAINT ck_ap_misstatement_response CHECK (status = 'IDENTIFIED' OR (response IS NOT NULL AND btrim(response) <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_misstatement_seq ON ap_misstatements (engagement_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_misstatement_engagement ON ap_misstatements (tenant_id, engagement_id, status);

CREATE TABLE IF NOT EXISTS ap_misstatement_history (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID NOT NULL,
    misstatement_id UUID NOT NULL REFERENCES ap_misstatements (id),
    action         VARCHAR(12) NOT NULL CHECK (action IN ('RAISED', 'EDITED', 'ADJUSTED', 'UNADJUSTED', 'REOPENED')),
    note           TEXT,
    profit_effect  NUMERIC(16, 2) NOT NULL,
    net_assets_effect NUMERIC(16, 2) NOT NULL,
    by_user        UUID NOT NULL,
    at             TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_ap_misstatement_history ON ap_misstatement_history (tenant_id, misstatement_id, at);

CREATE OR REPLACE FUNCTION ap_misstatement_history_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The misstatement history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_misstatement_history_fixed ON ap_misstatement_history;
CREATE TRIGGER trg_ap_misstatement_history_fixed BEFORE UPDATE OR DELETE ON ap_misstatement_history FOR EACH ROW EXECUTE FUNCTION ap_misstatement_history_fixed();

-- A misstatement is never deleted; it can be reopened or its record shows what happened.
CREATE OR REPLACE FUNCTION ap_misstatement_no_delete() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A misstatement cannot be deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_misstatement_no_delete ON ap_misstatements;
CREATE TRIGGER trg_ap_misstatement_no_delete BEFORE DELETE ON ap_misstatements FOR EACH ROW EXECUTE FUNCTION ap_misstatement_no_delete();
