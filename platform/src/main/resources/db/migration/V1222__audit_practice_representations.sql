-- Audit Practice: management representation letters. The firm writes the text; each version is a draft until requested,
-- then fixed. Management's signature (or refusal) is recorded as a fact. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_representations (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    engagement_id    UUID NOT NULL REFERENCES ap_engagements (id),
    version          INT NOT NULL,
    body             TEXT NOT NULL CHECK (length(btrim(body)) > 0),
    status           VARCHAR(12) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'REQUESTED', 'RECEIVED', 'DECLINED', 'SUPERSEDED')),
    created_by       UUID NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    requested_by     UUID,
    requested_on     DATE,
    signed_on        DATE,
    signed_by_name   VARCHAR(200),
    signed_by_title  VARCHAR(120),
    signed_reference VARCHAR(200),
    declined_reason  TEXT,
    superseded_at    TIMESTAMPTZ,
    CONSTRAINT ck_ap_rep_received CHECK (status <> 'RECEIVED' OR (signed_on IS NOT NULL AND signed_by_name IS NOT NULL AND length(btrim(signed_by_name)) > 0)),
    CONSTRAINT ck_ap_rep_declined CHECK (status <> 'DECLINED' OR declined_reason IS NOT NULL AND length(btrim(declined_reason)) > 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_rep_version ON ap_representations (engagement_id, version);
-- At most one letter is in progress (a draft, or requested and not yet answered) at a time.
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_rep_one_open ON ap_representations (engagement_id) WHERE status IN ('DRAFT', 'REQUESTED');

CREATE OR REPLACE FUNCTION ap_rep_is_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN RAISE EXCEPTION 'A representation letter that has been requested cannot be deleted'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status <> 'DRAFT' AND NEW.body IS DISTINCT FROM OLD.body THEN
        RAISE EXCEPTION 'The text of a requested representation letter cannot be changed; write a new version';
    END IF;
    IF OLD.status IN ('RECEIVED', 'DECLINED', 'SUPERSEDED') AND (NEW.signed_on IS DISTINCT FROM OLD.signed_on OR NEW.signed_by_name IS DISTINCT FROM OLD.signed_by_name
            OR NEW.declined_reason IS DISTINCT FROM OLD.declined_reason OR (NEW.status <> OLD.status AND NEW.status <> 'SUPERSEDED')) THEN
        RAISE EXCEPTION 'An answered representation letter cannot be changed';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_ap_rep_fixed ON ap_representations;
CREATE TRIGGER trg_ap_rep_fixed BEFORE UPDATE OR DELETE ON ap_representations
    FOR EACH ROW EXECUTE FUNCTION ap_rep_is_fixed();
