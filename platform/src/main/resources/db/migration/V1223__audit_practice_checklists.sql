-- Audit Practice: firm-written checklists on an engagement, for going-concern and subsequent-event work.
-- The firm writes every item; completing one needs a note. Changes are kept in an append-only history. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_check_items (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    list_kind     VARCHAR(20) NOT NULL CHECK (list_kind IN ('GOING_CONCERN', 'SUBSEQUENT_EVENTS')),
    seq           INT NOT NULL,
    text          TEXT NOT NULL CHECK (length(btrim(text)) > 0),
    item_date     DATE,
    status        VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'DONE', 'NOT_NEEDED')),
    note          TEXT,
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_by   UUID,
    resolved_at   TIMESTAMPTZ,
    CONSTRAINT ck_ap_check_note CHECK (status = 'OPEN' OR (note IS NOT NULL AND length(btrim(note)) > 0))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_check_seq ON ap_check_items (engagement_id, list_kind, seq);

CREATE TABLE IF NOT EXISTS ap_check_history (
    id        BIGSERIAL PRIMARY KEY,
    tenant_id UUID NOT NULL,
    item_id   UUID NOT NULL REFERENCES ap_check_items (id),
    action    VARCHAR(10) NOT NULL CHECK (action IN ('ADDED', 'EDITED', 'DONE', 'NOT_NEEDED', 'REOPENED')),
    note      TEXT,
    by_user   UUID NOT NULL,
    at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE OR REPLACE FUNCTION ap_check_history_is_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The checklist history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_check_history_fixed ON ap_check_history;
CREATE TRIGGER trg_ap_check_history_fixed BEFORE UPDATE OR DELETE ON ap_check_history
    FOR EACH ROW EXECUTE FUNCTION ap_check_history_is_append_only();

CREATE OR REPLACE FUNCTION ap_check_no_delete() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A checklist item cannot be deleted; mark it not needed with a note';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_check_no_delete ON ap_check_items;
CREATE TRIGGER trg_ap_check_no_delete BEFORE DELETE ON ap_check_items
    FOR EACH ROW EXECUTE FUNCTION ap_check_no_delete();
