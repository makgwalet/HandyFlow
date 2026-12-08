-- V1135: engagement lifecycle (gap G10).
-- 1. audit_engagement_declarations: each team member declares, for an engagement, whether they have a conflict of interest or an independence problem.
--    Append-only; the latest row per person counts. Declaring again (for example after circumstances change) adds a row.
-- 2. audit_engagement_start_requests: moving an engagement from PLANNING to FIELDWORK is requested and a different approver accepts it.
--    One open request per engagement. If anyone on the team has declared a conflict, approving needs a recorded reason (conflicts_accepted).
-- Nothing is back-filled and nothing existing is blocked: engagements already under way keep working and can ask to start whenever they like.
-- Re-runnable.

CREATE TABLE IF NOT EXISTS audit_engagement_declarations (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL,
    engagement_id UUID         NOT NULL REFERENCES audit_engagements (id),
    user_id       UUID         NOT NULL,
    has_conflict  BOOLEAN      NOT NULL,
    description   VARCHAR(500),
    declared_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_audit_declaration_text CHECK (has_conflict = FALSE OR (description IS NOT NULL AND length(trim(description)) >= 10))
);
CREATE INDEX IF NOT EXISTS idx_audit_engagement_declarations ON audit_engagement_declarations (tenant_id, engagement_id, user_id, declared_at DESC);

CREATE OR REPLACE FUNCTION audit_engagement_declarations_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_engagement_declarations is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_audit_engagement_declarations_immutable ON audit_engagement_declarations;
CREATE TRIGGER trg_audit_engagement_declarations_immutable BEFORE UPDATE OR DELETE ON audit_engagement_declarations
    FOR EACH ROW EXECUTE FUNCTION audit_engagement_declarations_immutable();

CREATE TABLE IF NOT EXISTS audit_engagement_start_requests (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    engagement_id       UUID         NOT NULL REFERENCES audit_engagements (id),
    note                VARCHAR(500),
    requested_by        UUID,
    requested_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    status              VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    decided_by          UUID,
    decided_at          TIMESTAMPTZ,
    decision_note       VARCHAR(500),
    separation_waived   BOOLEAN      NOT NULL DEFAULT FALSE,
    conflicts_accepted  BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX IF NOT EXISTS idx_audit_engagement_start_requests ON audit_engagement_start_requests (tenant_id, engagement_id, requested_at DESC);
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_engagement_start_pending ON audit_engagement_start_requests (engagement_id) WHERE status = 'PENDING';
