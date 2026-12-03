-- V1099: an append-only change history for annual audit plans. One row per change: an entry added, changed or removed, or the plan approved.
-- Changes to a plan that is no longer a draft carry a reason (enforced in the service). Rows can be added but never changed or deleted.
-- Each plan's revisions count 1, 2, 3 ... Nothing is back-filled: history starts from this release. Re-runnable.

CREATE TABLE IF NOT EXISTS audit_plan_changes (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         UUID         NOT NULL,
    plan_id           UUID         NOT NULL REFERENCES audit_annual_plans (id),
    revision          INTEGER      NOT NULL,
    change_type       VARCHAR(20)  NOT NULL CHECK (change_type IN ('ENTRY_ADDED', 'ENTRY_CHANGED', 'ENTRY_REMOVED', 'PLAN_APPROVED')),
    entry_id          UUID,
    universe_entry_name VARCHAR(200),
    summary           TEXT         NOT NULL,
    reason            VARCHAR(300),
    plan_status       VARCHAR(10)  NOT NULL,
    changed_by        UUID,
    changed_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_audit_plan_changes_revision UNIQUE (plan_id, revision)
);
CREATE INDEX IF NOT EXISTS idx_audit_plan_changes_plan ON audit_plan_changes (tenant_id, plan_id, revision DESC);

CREATE OR REPLACE FUNCTION audit_plan_changes_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_plan_changes is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_audit_plan_changes_immutable ON audit_plan_changes;
CREATE TRIGGER trg_audit_plan_changes_immutable BEFORE UPDATE OR DELETE ON audit_plan_changes
    FOR EACH ROW EXECUTE FUNCTION audit_plan_changes_immutable();
