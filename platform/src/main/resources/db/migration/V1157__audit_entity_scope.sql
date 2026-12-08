-- V1157: Internal Audit points at the shared entity model (G9, second part). Additive and re-runnable; nothing is enforced by this migration.
--  * A universe item can be linked to one or more legal entities (and a business unit of each). Existing items stay UNASSIGNED on purpose: nobody is guessed for them.
--    GROUP_WIDE says an item really does span the whole group and belongs to no single entity.
--  * An engagement carries an explicit list of the legal entities and business units in its scope. The list is the scope; there is no default of "everything".

ALTER TABLE audit_universe_entries ADD COLUMN IF NOT EXISTS entity_scope VARCHAR(12) NOT NULL DEFAULT 'UNASSIGNED';
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_audit_universe_entity_scope') THEN
        ALTER TABLE audit_universe_entries ADD CONSTRAINT chk_audit_universe_entity_scope CHECK (entity_scope IN ('UNASSIGNED', 'ASSIGNED', 'GROUP_WIDE'));
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS audit_universe_entity_links (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID NOT NULL REFERENCES tenants(id),
    universe_entry_id  UUID NOT NULL REFERENCES audit_universe_entries(id),
    legal_entity_id    UUID NOT NULL REFERENCES legal_entities(id),
    business_unit_id   UUID REFERENCES business_units(id),
    created_by         UUID,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_audit_universe_entity_links ON audit_universe_entity_links (universe_entry_id, legal_entity_id, COALESCE(business_unit_id, '00000000-0000-0000-0000-000000000000'::uuid));
CREATE INDEX IF NOT EXISTS ix_audit_universe_entity_links_entity ON audit_universe_entity_links (tenant_id, legal_entity_id);

CREATE TABLE IF NOT EXISTS audit_engagement_scope (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID NOT NULL REFERENCES tenants(id),
    engagement_id      UUID NOT NULL REFERENCES audit_engagements(id),
    legal_entity_id    UUID NOT NULL REFERENCES legal_entities(id),
    business_unit_id   UUID REFERENCES business_units(id),
    added_by           UUID,
    added_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    removed_by         UUID,
    removed_at         TIMESTAMPTZ
);
-- Removing keeps the row (who, when), so the scope an engagement had at any time can be shown.
CREATE UNIQUE INDEX IF NOT EXISTS ux_audit_engagement_scope_active ON audit_engagement_scope (engagement_id, legal_entity_id, COALESCE(business_unit_id, '00000000-0000-0000-0000-000000000000'::uuid)) WHERE removed_at IS NULL;
CREATE INDEX IF NOT EXISTS ix_audit_engagement_scope_entity ON audit_engagement_scope (tenant_id, legal_entity_id) WHERE removed_at IS NULL;
