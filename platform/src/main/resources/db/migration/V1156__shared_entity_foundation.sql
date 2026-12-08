-- V1156: shared entity foundation (G9). A platform-level model, not an Internal Audit one. Four things are kept apart on purpose:
--   Tenant (the customer account, already exists) / Organisation (a group a tenant reports as) / Legal entity (a registered company or similar) / Business unit (an internal division, not a legal person).
-- Registration identifiers are country-aware: nothing here assumes a South African company number. Tax references are a list of (country, type, reference).
-- Additive and re-runnable. Nothing existing is changed; fuel_legal_entities is left as it is (see docs/internalaudit/02) until a mapping is agreed.

CREATE TABLE IF NOT EXISTS organisations (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL REFERENCES tenants(id),
    name        VARCHAR(255) NOT NULL,
    code        VARCHAR(50),
    is_default  BOOLEAN NOT NULL DEFAULT FALSE,
    status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT organisations_status_chk CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_organisations_tenant_name ON organisations (tenant_id, lower(name));
CREATE UNIQUE INDEX IF NOT EXISTS ux_organisations_tenant_default ON organisations (tenant_id) WHERE is_default;

CREATE TABLE IF NOT EXISTS legal_entities (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id                   UUID NOT NULL REFERENCES tenants(id),
    organisation_id             UUID NOT NULL REFERENCES organisations(id),
    legal_name                  VARCHAR(255) NOT NULL,
    trading_name                VARCHAR(255),
    entity_type                 VARCHAR(30) NOT NULL DEFAULT 'COMPANY',
    registration_country        VARCHAR(2),
    registration_number         VARCHAR(100),
    tax_registration_references JSONB NOT NULL DEFAULT '[]'::jsonb,
    incorporation_date          DATE,
    status                      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    parent_entity_id            UUID REFERENCES legal_entities(id),
    effective_from              DATE,
    effective_to                DATE,
    legacy_source               VARCHAR(50),
    legacy_source_id            UUID,
    created_by                  UUID,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT legal_entities_status_chk CHECK (status IN ('ACTIVE', 'DORMANT', 'DISSOLVED', 'SOLD')),
    CONSTRAINT legal_entities_type_chk CHECK (entity_type IN ('COMPANY', 'PARTNERSHIP', 'TRUST', 'SOLE_PROPRIETOR', 'BRANCH', 'JOINT_VENTURE', 'NON_PROFIT', 'PUBLIC_BODY', 'OTHER')),
    CONSTRAINT legal_entities_dates_chk CHECK (effective_to IS NULL OR effective_from IS NULL OR effective_to >= effective_from),
    CONSTRAINT legal_entities_not_own_parent_chk CHECK (parent_entity_id IS NULL OR parent_entity_id <> id)
);
CREATE INDEX IF NOT EXISTS ix_legal_entities_tenant ON legal_entities (tenant_id, status);
CREATE INDEX IF NOT EXISTS ix_legal_entities_org ON legal_entities (organisation_id);
CREATE INDEX IF NOT EXISTS ix_legal_entities_parent ON legal_entities (parent_entity_id);
-- The same registration number in the same country is the same entity, within one tenant.
CREATE UNIQUE INDEX IF NOT EXISTS ux_legal_entities_registration ON legal_entities (tenant_id, registration_country, lower(registration_number))
    WHERE registration_number IS NOT NULL AND registration_country IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_legal_entities_legacy ON legal_entities (tenant_id, legacy_source, legacy_source_id) WHERE legacy_source IS NOT NULL;

-- An organisation can also relate to an entity it does not own (an affiliate, a managed or associated entity). Owned entities use legal_entities.organisation_id.
CREATE TABLE IF NOT EXISTS organisation_entity_relationships (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID NOT NULL REFERENCES tenants(id),
    organisation_id   UUID NOT NULL REFERENCES organisations(id),
    legal_entity_id   UUID NOT NULL REFERENCES legal_entities(id),
    relationship_type VARCHAR(30) NOT NULL,
    effective_from    DATE,
    effective_to      DATE,
    created_by        UUID,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT org_entity_rel_type_chk CHECK (relationship_type IN ('AFFILIATE', 'MANAGED', 'ASSOCIATE', 'JOINT_VENTURE', 'OTHER')),
    CONSTRAINT org_entity_rel_dates_chk CHECK (effective_to IS NULL OR effective_from IS NULL OR effective_to >= effective_from)
);
CREATE INDEX IF NOT EXISTS ix_org_entity_rel_org ON organisation_entity_relationships (tenant_id, organisation_id);
CREATE INDEX IF NOT EXISTS ix_org_entity_rel_entity ON organisation_entity_relationships (legal_entity_id);

CREATE TABLE IF NOT EXISTS business_units (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID NOT NULL REFERENCES tenants(id),
    legal_entity_id     UUID NOT NULL REFERENCES legal_entities(id),
    parent_unit_id      UUID REFERENCES business_units(id),
    name                VARCHAR(255) NOT NULL,
    code                VARCHAR(50),
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by          UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT business_units_status_chk CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT business_units_not_own_parent_chk CHECK (parent_unit_id IS NULL OR parent_unit_id <> id)
);
CREATE INDEX IF NOT EXISTS ix_business_units_entity ON business_units (tenant_id, legal_entity_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_business_units_name ON business_units (legal_entity_id, lower(name));

-- Relationships between legal entities that are not simply parent and child: ownership shares, joint ventures, branches of, and so on.
CREATE TABLE IF NOT EXISTS entity_relationships (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID NOT NULL REFERENCES tenants(id),
    from_entity_id    UUID NOT NULL REFERENCES legal_entities(id),
    to_entity_id      UUID NOT NULL REFERENCES legal_entities(id),
    relationship_type VARCHAR(30) NOT NULL,
    ownership_percent NUMERIC(6,3),
    effective_from    DATE,
    effective_to      DATE,
    note              TEXT,
    created_by        UUID,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT entity_rel_type_chk CHECK (relationship_type IN ('SUBSIDIARY_OF', 'BRANCH_OF', 'JOINT_VENTURE_WITH', 'ASSOCIATE_OF', 'SHAREHOLDER_OF', 'OTHER')),
    CONSTRAINT entity_rel_not_self_chk CHECK (from_entity_id <> to_entity_id),
    CONSTRAINT entity_rel_pct_chk CHECK (ownership_percent IS NULL OR (ownership_percent >= 0 AND ownership_percent <= 100)),
    CONSTRAINT entity_rel_dates_chk CHECK (effective_to IS NULL OR effective_from IS NULL OR effective_to >= effective_from)
);
CREATE INDEX IF NOT EXISTS ix_entity_rel_from ON entity_relationships (tenant_id, from_entity_id);
CREATE INDEX IF NOT EXISTS ix_entity_rel_to ON entity_relationships (tenant_id, to_entity_id);

-- Who is assigned to which scope. A user sees an entity only through an assignment here (or a portfolio grant, which is an assignment at ORGANISATION level).
-- The access hierarchy is TENANT -> ORGANISATION -> LEGAL_ENTITY -> BUSINESS_UNIT; an assignment at a level covers the levels beneath it and no others.
CREATE TABLE IF NOT EXISTS entity_user_assignments (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL REFERENCES tenants(id),
    user_id         UUID NOT NULL,
    scope_type      VARCHAR(20) NOT NULL,
    scope_id        UUID NOT NULL,
    role_label      VARCHAR(60),
    effective_from  DATE,
    effective_to    DATE,
    created_by      UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    ended_at        TIMESTAMPTZ,
    ended_by        UUID,
    CONSTRAINT entity_assign_scope_chk CHECK (scope_type IN ('ORGANISATION', 'LEGAL_ENTITY', 'BUSINESS_UNIT')),
    CONSTRAINT entity_assign_dates_chk CHECK (effective_to IS NULL OR effective_from IS NULL OR effective_to >= effective_from)
);
CREATE INDEX IF NOT EXISTS ix_entity_assign_user ON entity_user_assignments (tenant_id, user_id) WHERE ended_at IS NULL;
CREATE INDEX IF NOT EXISTS ix_entity_assign_scope ON entity_user_assignments (tenant_id, scope_type, scope_id) WHERE ended_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_entity_assign_active ON entity_user_assignments (tenant_id, user_id, scope_type, scope_id) WHERE ended_at IS NULL;

-- Append-only history of status changes on a legal entity (dormant, dissolved, sold), with the reason.
CREATE TABLE IF NOT EXISTS entity_status_history (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL REFERENCES tenants(id),
    legal_entity_id UUID NOT NULL REFERENCES legal_entities(id),
    from_status     VARCHAR(20),
    to_status       VARCHAR(20) NOT NULL,
    reason          TEXT,
    changed_by      UUID,
    changed_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_entity_status_history ON entity_status_history (tenant_id, legal_entity_id, changed_at DESC);

-- Permissions. The directory of entities is readable by anyone who can read it; managing it is an administrator's job.
-- Seeing the entity directory does NOT give access to any audit work on an entity; that is scoped by assignment (see docs/internalaudit/04).
INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ENTITY_READ', 'See the organisations, legal entities and business units of the business'),
    (gen_random_uuid(), 'ENTITY_MANAGE', 'Create and change organisations, legal entities, business units and their relationships')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('ENTITY_READ', 'organisation', 'entity', 'READ', 'NORMAL', false, 'ADMIN'),
    ('ENTITY_MANAGE', 'organisation', 'entity', 'MANAGE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

-- Continuity: roles that already hold the Internal Audit read or admin permission also get the matching entity permission, so the entity pickers work on day one.
INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_READ'
  JOIN permissions np ON np.name = 'ENTITY_READ'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_ADMIN'
  JOIN permissions np ON np.name = 'ENTITY_MANAGE'
ON CONFLICT DO NOTHING;
