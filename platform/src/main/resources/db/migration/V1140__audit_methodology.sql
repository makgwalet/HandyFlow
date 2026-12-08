-- V1140: versioned audit methodology and its mapping to standards (gap G15).
-- A methodology version is the company's own audit manual in numbered requirements. Each requirement may carry the company's own reference to a standard
-- (free text, for example "IIA 2200"); this is the company's mapping, not a claim that it conforms to any standard.
-- Draft versions can be edited; a published version cannot be changed or deleted (a new version is made instead). Publishing a version retires the previous one.
-- An engagement is pinned to the version it follows, and records for each requirement whether it was done, not applicable or deviated from (with a reason).
-- Nothing existing is changed. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_methodology_versions (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL,
    version_label VARCHAR(30)  NOT NULL,
    title         VARCHAR(200) NOT NULL,
    summary       VARCHAR(1000),
    status        VARCHAR(10)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PUBLISHED', 'RETIRED')),
    created_by    UUID,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_by  UUID,
    published_at  TIMESTAMPTZ,
    retired_at    TIMESTAMPTZ,
    UNIQUE (tenant_id, version_label)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_methodology_one_published ON audit_methodology_versions (tenant_id) WHERE status = 'PUBLISHED';

CREATE TABLE IF NOT EXISTS audit_methodology_items (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID         NOT NULL,
    version_id         UUID         NOT NULL REFERENCES audit_methodology_versions (id),
    reference          VARCHAR(30)  NOT NULL,
    title              VARCHAR(200) NOT NULL,
    requirement        VARCHAR(1000),
    standard_reference VARCHAR(100),
    stage              VARCHAR(10)  NOT NULL CHECK (stage IN ('PLANNING', 'FIELDWORK', 'REPORTING', 'CLOSURE')),
    sort_order         INTEGER      NOT NULL DEFAULT 0,
    UNIQUE (version_id, reference)
);

CREATE OR REPLACE FUNCTION audit_methodology_frozen() RETURNS trigger AS $$
DECLARE v_status VARCHAR(10);
BEGIN
    IF TG_TABLE_NAME = 'audit_methodology_versions' THEN
        IF TG_OP = 'DELETE' THEN
            IF OLD.status <> 'DRAFT' THEN RAISE EXCEPTION 'a published methodology version cannot be deleted'; END IF;
            RETURN OLD;
        END IF;
        IF OLD.status <> 'DRAFT' AND (NEW.version_label <> OLD.version_label OR NEW.title <> OLD.title OR NEW.summary IS DISTINCT FROM OLD.summary OR NEW.tenant_id <> OLD.tenant_id) THEN
            RAISE EXCEPTION 'a published methodology version cannot be edited; make a new version';
        END IF;
        IF OLD.status = 'RETIRED' AND NEW.status <> 'RETIRED' THEN RAISE EXCEPTION 'a retired methodology version cannot be reopened'; END IF;
        RETURN NEW;
    END IF;
    SELECT status INTO v_status FROM audit_methodology_versions WHERE id = COALESCE(NEW.version_id, OLD.version_id);
    IF v_status IS NOT NULL AND v_status <> 'DRAFT' THEN RAISE EXCEPTION 'the requirements of a published methodology version cannot be changed'; END IF;
    RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_audit_methodology_versions_frozen ON audit_methodology_versions;
CREATE TRIGGER trg_audit_methodology_versions_frozen BEFORE UPDATE OR DELETE ON audit_methodology_versions FOR EACH ROW EXECUTE FUNCTION audit_methodology_frozen();
DROP TRIGGER IF EXISTS trg_audit_methodology_items_frozen ON audit_methodology_items;
CREATE TRIGGER trg_audit_methodology_items_frozen BEFORE INSERT OR UPDATE OR DELETE ON audit_methodology_items FOR EACH ROW EXECUTE FUNCTION audit_methodology_frozen();

CREATE TABLE IF NOT EXISTS audit_engagement_methodology (
    engagement_id UUID PRIMARY KEY REFERENCES audit_engagements (id),
    tenant_id     UUID        NOT NULL,
    version_id    UUID        NOT NULL REFERENCES audit_methodology_versions (id),
    pinned_by     UUID,
    pinned_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS audit_engagement_methodology_checks (
    engagement_id UUID        NOT NULL REFERENCES audit_engagements (id),
    item_id       UUID        NOT NULL REFERENCES audit_methodology_items (id),
    tenant_id     UUID        NOT NULL,
    outcome       VARCHAR(15) NOT NULL CHECK (outcome IN ('DONE', 'NOT_APPLICABLE', 'DEVIATION')),
    note          VARCHAR(500),
    checked_by    UUID,
    checked_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (engagement_id, item_id),
    CONSTRAINT chk_audit_methodology_note CHECK (outcome = 'DONE' OR (note IS NOT NULL AND length(trim(note)) >= 10))
);
