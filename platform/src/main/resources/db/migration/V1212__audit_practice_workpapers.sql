-- Audit Practice: workpapers with preparer and reviewer sign-off, a lock, and review notes.
-- A locked workpaper cannot be changed or deleted. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_workpapers (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID NOT NULL,
    engagement_id       UUID NOT NULL REFERENCES ap_engagements (id),
    seq                 INT NOT NULL,
    title               VARCHAR(300) NOT NULL,
    body                TEXT NOT NULL DEFAULT '',
    fs_caption          VARCHAR(200),
    step_id             UUID REFERENCES ap_programme_steps (id) ON DELETE SET NULL,
    template_version_id UUID REFERENCES ap_method_versions (id),
    status              VARCHAR(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PREPARED', 'REVIEWED', 'LOCKED')),
    created_by          UUID NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    prepared_by         UUID,
    prepared_at         TIMESTAMPTZ,
    reviewed_by         UUID,
    reviewed_at         TIMESTAMPTZ,
    locked_by           UUID,
    locked_at           TIMESTAMPTZ,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_workpaper_seq ON ap_workpapers (engagement_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_workpaper_engagement ON ap_workpapers (tenant_id, engagement_id);

CREATE OR REPLACE FUNCTION ap_workpaper_lock() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN RAISE EXCEPTION 'A workpaper that has been signed off cannot be deleted'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status = 'LOCKED' THEN RAISE EXCEPTION 'A locked workpaper cannot be changed'; END IF;
    IF OLD.status <> 'DRAFT' AND NEW.status = OLD.status AND (NEW.title IS DISTINCT FROM OLD.title OR NEW.body IS DISTINCT FROM OLD.body) THEN
        RAISE EXCEPTION 'The content of a signed-off workpaper cannot be changed; return it to the preparer first';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_workpaper_lock ON ap_workpapers;
CREATE TRIGGER trg_ap_workpaper_lock BEFORE UPDATE OR DELETE ON ap_workpapers
    FOR EACH ROW EXECUTE FUNCTION ap_workpaper_lock();

CREATE TABLE IF NOT EXISTS ap_review_notes (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL,
    workpaper_id UUID NOT NULL REFERENCES ap_workpapers (id),
    seq          INT NOT NULL,
    note         TEXT NOT NULL,
    status       VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'ANSWERED', 'CLEARED')),
    raised_by    UUID NOT NULL,
    raised_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    response     TEXT,
    responded_by UUID,
    responded_at TIMESTAMPTZ,
    cleared_by   UUID,
    cleared_at   TIMESTAMPTZ,
    CONSTRAINT ck_ap_note_answered CHECK (status = 'OPEN' OR (response IS NOT NULL AND btrim(response) <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_note_seq ON ap_review_notes (workpaper_id, seq);

-- Review notes are a record: the note text and who raised it never change, and they are never deleted.
CREATE OR REPLACE FUNCTION ap_review_note_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A review note cannot be deleted'; END IF;
    IF NEW.note IS DISTINCT FROM OLD.note OR NEW.raised_by IS DISTINCT FROM OLD.raised_by OR NEW.workpaper_id IS DISTINCT FROM OLD.workpaper_id THEN
        RAISE EXCEPTION 'A review note cannot be rewritten; raise a new one';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_review_note_fixed ON ap_review_notes;
CREATE TRIGGER trg_ap_review_note_fixed BEFORE UPDATE OR DELETE ON ap_review_notes
    FOR EACH ROW EXECUTE FUNCTION ap_review_note_fixed();
