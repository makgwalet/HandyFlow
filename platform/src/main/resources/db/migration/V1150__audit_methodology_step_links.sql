-- V1150: a methodology requirement can point at the programme steps of the engagement that carry it out (gap G15).
-- A pointer only: the requirement's outcome is still recorded by a person. Nothing existing is changed. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_methodology_step_links (
    engagement_id UUID        NOT NULL,
    item_id       UUID        NOT NULL REFERENCES audit_methodology_items (id),
    step_id       UUID        NOT NULL REFERENCES audit_programme_steps (id),
    tenant_id     UUID        NOT NULL,
    linked_by     UUID,
    linked_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (engagement_id, item_id, step_id)
);
CREATE INDEX IF NOT EXISTS idx_audit_methodology_step_links_step ON audit_methodology_step_links (step_id);
