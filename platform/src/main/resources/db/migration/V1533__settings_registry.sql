-- V1533: the history of settings, and the values of single branches. What a setting is stands in code (shared.SettingsContributor); this table holds what was chosen.
--
--   * A company's own values stay in the tables where the modules keep them. Nothing is copied by this migration. The first change through Settings also writes down the value
--     that was there before (kind FOUND), so it can be restored.
--   * The value of a legal entity, branch or site exists only here. The nearest one wins: unit, the units above it, legal entity, company, standard value.
--   * Lines are added, never changed: only state, note and closed_* move. A cancelled module keeps its lines, and they count again when the module comes back.
--   * Permissions: none are added. Each setting names the rights that its old screen already asked for.
--
-- Undo (the company's values stay as they are now, because they are in the modules' tables; branches lose their own values):
--   DROP TABLE setting_versions;  DROP FUNCTION setting_versions_keep();

CREATE TABLE setting_versions (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    setting_key   VARCHAR(100) NOT NULL,
    entity_id     UUID         REFERENCES legal_entities (id),
    unit_id       UUID,
    version       INTEGER      NOT NULL,
    kind          VARCHAR(8)   NOT NULL CONSTRAINT ck_setting_versions_kind CHECK (kind IN ('SET', 'RESET', 'FOUND')),
    state         VARCHAR(10)  NOT NULL CONSTRAINT ck_setting_versions_state CHECK (state IN ('LIVE', 'BOOKED', 'CANCELLED', 'FAILED')),
    shape         SMALLINT     NOT NULL DEFAULT 1,
    value         JSONB,
    value_before  JSONB,
    secret        BOOLEAN      NOT NULL DEFAULT FALSE,
    starts_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    change_id     UUID         NOT NULL,
    changed_by    UUID,
    changed_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reason        VARCHAR(300),
    closed_by     UUID,
    closed_at     TIMESTAMPTZ,
    note          VARCHAR(500),
    CONSTRAINT ck_setting_versions_place CHECK (entity_id IS NULL OR unit_id IS NULL),
    CONSTRAINT uq_setting_versions UNIQUE NULLS NOT DISTINCT (tenant_id, setting_key, entity_id, unit_id, version),
    FOREIGN KEY (tenant_id, unit_id) REFERENCES org_units (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_setting_versions_places ON setting_versions (tenant_id, setting_key, starts_at DESC) WHERE entity_id IS NOT NULL OR unit_id IS NOT NULL;
CREATE INDEX idx_setting_versions_booked ON setting_versions (starts_at) WHERE state = 'BOOKED';
COMMENT ON TABLE setting_versions IS 'Every change of a setting. Both entity_id and unit_id empty: the company';
COMMENT ON COLUMN setting_versions.kind IS 'RESET: back to what applies above it. FOUND: what the module held when Settings first saw it, or saw that it was changed elsewhere';
COMMENT ON COLUMN setting_versions.state IS 'BOOKED: starts at starts_at. For the company a job then writes it into the module; FAILED with a note when the module refused it';
COMMENT ON COLUMN setting_versions.secret IS 'value and value_before are one encrypted text each';
COMMENT ON COLUMN setting_versions.shape IS 'SettingDefinition.shape at the time';

CREATE FUNCTION setting_versions_keep() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.tenant_id, NEW.setting_key, NEW.version, NEW.kind, NEW.shape, NEW.secret, NEW.starts_at, NEW.changed_at) IS DISTINCT FROM (OLD.tenant_id, OLD.setting_key, OLD.version, OLD.kind, OLD.shape, OLD.secret, OLD.starts_at, OLD.changed_at)
       OR NEW.value IS DISTINCT FROM OLD.value OR NEW.value_before IS DISTINCT FROM OLD.value_before OR NEW.entity_id IS DISTINCT FROM OLD.entity_id OR NEW.unit_id IS DISTINCT FROM OLD.unit_id
       OR NEW.changed_by IS DISTINCT FROM OLD.changed_by OR NEW.reason IS DISTINCT FROM OLD.reason THEN
        RAISE EXCEPTION 'A line of setting_versions is never changed; add a new version';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_setting_versions_keep BEFORE UPDATE ON setting_versions FOR EACH ROW EXECUTE FUNCTION setting_versions_keep();
