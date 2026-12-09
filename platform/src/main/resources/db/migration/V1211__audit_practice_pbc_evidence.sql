-- Audit Practice: the firm's request list for the client (PBC) and an index of the evidence received or obtained.
-- Files stay where the firm keeps them: the index records what and where, not the file. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_pbc_items (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID NOT NULL,
    engagement_id  UUID NOT NULL REFERENCES ap_engagements (id),
    seq            INT NOT NULL,
    title          VARCHAR(300) NOT NULL,
    description    TEXT,
    fs_caption     VARCHAR(200),
    requested_from VARCHAR(200),
    due_date       DATE,
    status         VARCHAR(14) NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED', 'RECEIVED', 'ACCEPTED', 'RETURNED', 'NOT_AVAILABLE')),
    created_by     UUID NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_pbc_seq ON ap_pbc_items (engagement_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_pbc_engagement ON ap_pbc_items (tenant_id, engagement_id);

CREATE TABLE IF NOT EXISTS ap_pbc_history (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    item_id   UUID NOT NULL REFERENCES ap_pbc_items (id),
    from_status VARCHAR(14),
    to_status VARCHAR(14) NOT NULL,
    note      TEXT,
    by_user   UUID NOT NULL,
    at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_ap_pbc_history ON ap_pbc_history (tenant_id, item_id, at);

CREATE OR REPLACE FUNCTION ap_pbc_history_is_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The request history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_pbc_history_append_only ON ap_pbc_history;
CREATE TRIGGER trg_ap_pbc_history_append_only BEFORE UPDATE OR DELETE ON ap_pbc_history
    FOR EACH ROW EXECUTE FUNCTION ap_pbc_history_is_append_only();

CREATE TABLE IF NOT EXISTS ap_evidence (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    pbc_id        UUID REFERENCES ap_pbc_items (id),
    step_id       UUID REFERENCES ap_programme_steps (id) ON DELETE SET NULL,
    title         VARCHAR(300) NOT NULL,
    description   TEXT,
    source        VARCHAR(12) NOT NULL DEFAULT 'CLIENT' CHECK (source IN ('CLIENT', 'FIRM', 'THIRD_PARTY')),
    file_name     VARCHAR(300),
    file_ref      VARCHAR(500),
    received_on   DATE NOT NULL,
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_evidence_where CHECK (file_name IS NOT NULL OR file_ref IS NOT NULL OR description IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS ix_ap_evidence_engagement ON ap_evidence (tenant_id, engagement_id);
CREATE INDEX IF NOT EXISTS ix_ap_evidence_pbc ON ap_evidence (pbc_id);
