-- V1149: a methodology requirement can point at the workpaper files that show it was met (gap G15).
-- It is a pointer only: the requirement's outcome is still recorded by a person. Nothing existing is changed. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_methodology_evidence (
    engagement_id UUID        NOT NULL,
    item_id       UUID        NOT NULL REFERENCES audit_methodology_items (id),
    workpaper_id  UUID        NOT NULL REFERENCES audit_workpaper_files (id),
    tenant_id     UUID        NOT NULL,
    linked_by     UUID,
    linked_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (engagement_id, item_id, workpaper_id)
);
CREATE INDEX IF NOT EXISTS idx_audit_methodology_evidence_workpaper ON audit_methodology_evidence (workpaper_id);
