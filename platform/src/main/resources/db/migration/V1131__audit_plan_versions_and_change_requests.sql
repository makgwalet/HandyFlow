-- V1131: plan versions and approval of a changed plan.
-- 1. audit_plan_versions: a full snapshot of a plan's entries each time the plan is approved (version 1) or an approved plan is changed
--    (next version). Append-only. Nothing is back-filled: a plan approved before this release has no version 1, and its first recorded
--    version is the first change after this release.
-- 2. audit_plan_change_requests: once a plan is approved or active, entries are no longer added or changed directly. Someone asks, with a
--    reason, and a different approver accepts or rejects. Approving applies the change and writes the next version.
-- Re-runnable.

CREATE TABLE IF NOT EXISTS audit_plan_versions (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL,
    plan_id      UUID         NOT NULL REFERENCES audit_annual_plans (id),
    version      INTEGER      NOT NULL,
    source       VARCHAR(10)  NOT NULL CHECK (source IN ('APPROVAL', 'CHANGE')),
    reason       VARCHAR(500),
    request_id   UUID,
    entries      JSONB        NOT NULL,
    created_by   UUID,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_audit_plan_versions UNIQUE (plan_id, version)
);
CREATE INDEX IF NOT EXISTS idx_audit_plan_versions_plan ON audit_plan_versions (tenant_id, plan_id, version DESC);

CREATE OR REPLACE FUNCTION audit_plan_versions_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_plan_versions is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_audit_plan_versions_immutable ON audit_plan_versions;
CREATE TRIGGER trg_audit_plan_versions_immutable BEFORE UPDATE OR DELETE ON audit_plan_versions
    FOR EACH ROW EXECUTE FUNCTION audit_plan_versions_immutable();

CREATE TABLE IF NOT EXISTS audit_plan_change_requests (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID         NOT NULL,
    plan_id             UUID         NOT NULL REFERENCES audit_annual_plans (id),
    change_type         VARCHAR(12)  NOT NULL CHECK (change_type IN ('ADD_ENTRY', 'CHANGE_ENTRY')),
    entry_id            UUID         REFERENCES audit_plan_entries (id),
    universe_entry_id   UUID         REFERENCES audit_universe_entries (id),
    risk_assessment_id  UUID,
    planned_quarter     SMALLINT     CHECK (planned_quarter IS NULL OR planned_quarter BETWEEN 1 AND 4),
    rationale           TEXT,
    entry_status        VARCHAR(15)  CHECK (entry_status IS NULL OR entry_status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED', 'DEFERRED')),
    summary             VARCHAR(500) NOT NULL,
    reason              VARCHAR(300) NOT NULL,
    requested_by        UUID,
    requested_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    status              VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    decided_by          UUID,
    decided_at          TIMESTAMPTZ,
    decision_note       VARCHAR(500),
    separation_waived   BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT chk_audit_plan_change_target CHECK (
        (change_type = 'ADD_ENTRY' AND universe_entry_id IS NOT NULL AND entry_id IS NULL)
        OR (change_type = 'CHANGE_ENTRY' AND entry_id IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_audit_plan_change_requests_plan ON audit_plan_change_requests (tenant_id, plan_id, requested_at DESC);
-- One open request per entry, and one open request to add a given area to a plan.
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_plan_change_requests_entry ON audit_plan_change_requests (entry_id) WHERE status = 'PENDING' AND entry_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_plan_change_requests_add ON audit_plan_change_requests (plan_id, universe_entry_id) WHERE status = 'PENDING' AND change_type = 'ADD_ENTRY';
