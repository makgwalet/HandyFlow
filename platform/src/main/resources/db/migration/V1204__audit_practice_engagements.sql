-- Audit Practice: the firm's engagements, with acceptance, team, independence declarations and an append-only status history.
-- Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_engagements (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL,
    reference       VARCHAR(20) NOT NULL,
    client_id       UUID NOT NULL REFERENCES ap_clients (id),
    entity_id       UUID REFERENCES ap_client_entities (id),
    name            VARCHAR(200) NOT NULL,
    engagement_type VARCHAR(30) NOT NULL CHECK (engagement_type IN ('AUDIT', 'REVIEW', 'AGREED_UPON_PROCEDURES', 'OTHER_ASSURANCE')),
    period_start    DATE NOT NULL,
    period_end      DATE NOT NULL,
    status          VARCHAR(25) NOT NULL DEFAULT 'PROPOSAL' CHECK (status IN
        ('PROPOSAL', 'ACCEPTANCE_PENDING', 'ACCEPTED', 'DECLINED', 'PLANNING', 'FIELDWORK', 'REVIEW', 'REPORTING', 'COMPLETED', 'ARCHIVED')),
    created_by      UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (period_end >= period_start)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_engagement_ref ON ap_engagements (tenant_id, reference);
CREATE INDEX IF NOT EXISTS idx_ap_engagement_client ON ap_engagements (tenant_id, client_id);

CREATE TABLE IF NOT EXISTS ap_engagement_acceptance (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL,
    engagement_id   UUID NOT NULL UNIQUE REFERENCES ap_engagements (id),
    integrity_ok    BOOLEAN NOT NULL,
    competence_ok   BOOLEAN NOT NULL,
    resources_ok    BOOLEAN NOT NULL,
    conflicts_ok    BOOLEAN NOT NULL,
    risk_rating     VARCHAR(10) NOT NULL CHECK (risk_rating IN ('LOW', 'MEDIUM', 'HIGH')),
    notes           TEXT,
    status          VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'DECLINED')),
    requested_by    UUID NOT NULL,
    requested_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by      UUID,
    decided_at      TIMESTAMPTZ,
    decision_note   TEXT
);

CREATE TABLE IF NOT EXISTS ap_engagement_team (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    member_id     UUID NOT NULL REFERENCES ap_members (id),
    team_role     VARCHAR(20) NOT NULL CHECK (team_role IN ('PARTNER', 'MANAGER', 'SUPERVISOR', 'SENIOR', 'ASSOCIATE', 'SPECIALIST', 'QUALITY_REVIEWER')),
    active        BOOLEAN NOT NULL DEFAULT TRUE,
    added_by      UUID,
    added_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_team_member ON ap_engagement_team (engagement_id, member_id);

CREATE TABLE IF NOT EXISTS ap_independence (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID NOT NULL,
    engagement_id      UUID NOT NULL REFERENCES ap_engagements (id),
    user_id            UUID NOT NULL,
    status             VARCHAR(12) NOT NULL CHECK (status IN ('INDEPENDENT', 'THREAT')),
    threat_description TEXT,
    safeguards         TEXT,
    declared_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolution         VARCHAR(30) CHECK (resolution IN ('ACCEPTED_WITH_SAFEGUARDS', 'REMOVE_FROM_TEAM')),
    resolved_by        UUID,
    resolved_at        TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_independence ON ap_independence (engagement_id, user_id);

-- Append-only: who moved an engagement from one status to another, and why.
CREATE TABLE IF NOT EXISTS ap_engagement_history (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL,
    from_status   VARCHAR(25),
    to_status     VARCHAR(25) NOT NULL,
    changed_by    UUID,
    note          TEXT,
    changed_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ap_history_engagement ON ap_engagement_history (tenant_id, engagement_id, changed_at);

CREATE OR REPLACE FUNCTION ap_history_is_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The engagement history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_ap_history_no_change ON ap_engagement_history;
CREATE TRIGGER trg_ap_history_no_change BEFORE UPDATE OR DELETE ON ap_engagement_history
    FOR EACH ROW EXECUTE FUNCTION ap_history_is_append_only();
