-- Audit Practice (module key auditpractice): the audit firm's own workspace. First slice: firm profile, offices, staff with firm roles,
-- and the client register (clients, legal entities with group structure, contacts). Re-runnable.
--
-- Permissions: AUDITPRACTICE_READ (see), AUDITPRACTICE_MANAGE (offices, clients, entities, contacts), AUDITPRACTICE_ADMIN (firm profile,
-- staff and roles). Given to the ADMIN role of every business, as Bookkeeping did; a business only sees the module once it has it.
-- The catalogue price is 0 here: pricing is decided by the owner, not by this migration.

INSERT INTO module_catalogue (key, name, description, monthly_price, icon, category, sort_order, is_active)
VALUES ('auditpractice', 'Audit Practice',
        'For audit firms: firm profile, offices, staff and roles, and the register of audit clients with their legal entities, group structure and contacts. Engagements, planning, evidence and workpapers build on it.',
        0, 'FileSearch', 'COMPLIANCE', 202, true)
ON CONFLICT (key) DO NOTHING;

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'AUDITPRACTICE_READ',   'See the audit firm''s profile, offices, staff and client register'),
    (gen_random_uuid(), 'AUDITPRACTICE_MANAGE', 'Manage offices, audit clients, their legal entities and contacts'),
    (gen_random_uuid(), 'AUDITPRACTICE_ADMIN',  'Manage the firm profile, staff and their firm roles')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = 'auditpractice', resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = false, grantable_by = 'ADMIN'
  FROM (VALUES
    ('AUDITPRACTICE_READ',   'practice', 'READ',   'NORMAL'),
    ('AUDITPRACTICE_MANAGE', 'practice', 'MANAGE', 'SENSITIVE'),
    ('AUDITPRACTICE_ADMIN',  'practice', 'ADMIN',  'SENSITIVE')
  ) AS v(name, resource, verb, sensitivity)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM roles r
  CROSS JOIN permissions p
 WHERE r.name = 'ADMIN' AND p.name IN ('AUDITPRACTICE_READ', 'AUDITPRACTICE_MANAGE', 'AUDITPRACTICE_ADMIN')
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS ap_firms (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID NOT NULL UNIQUE,
    name                VARCHAR(200) NOT NULL,
    registration_no     VARCHAR(60),
    professional_body_no VARCHAR(60),
    address             TEXT,
    email               VARCHAR(255),
    phone               VARCHAR(50),
    updated_by          UUID,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS ap_offices (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    name       VARCHAR(120) NOT NULL,
    address    TEXT,
    active     BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_office_name ON ap_offices (tenant_id, lower(name));

CREATE TABLE IF NOT EXISTS ap_members (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    user_id    UUID NOT NULL,
    role       VARCHAR(40) NOT NULL CHECK (role IN ('FIRM_OWNER','FIRM_ADMINISTRATOR','MANAGING_PARTNER','QUALITY_MANAGEMENT_PARTNER',
        'ENGAGEMENT_PARTNER','ENGAGEMENT_MANAGER','AUDIT_SUPERVISOR','SENIOR_AUDITOR','AUDIT_ASSOCIATE','INDEPENDENT_REVIEWER',
        'TECHNICAL_SPECIALIST','IT_AUDIT_SPECIALIST','TAX_SPECIALIST','DATA_ANALYST','ENGAGEMENT_ADMINISTRATOR','READ_ONLY_INSPECTOR')),
    office_id  UUID REFERENCES ap_offices (id),
    active     BOOLEAN NOT NULL DEFAULT TRUE,
    added_by   UUID,
    added_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ap_member UNIQUE (tenant_id, user_id, role)
);
CREATE INDEX IF NOT EXISTS idx_ap_members_user ON ap_members (tenant_id, user_id);

CREATE TABLE IF NOT EXISTS ap_clients (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL,
    name            VARCHAR(200) NOT NULL,
    registration_no VARCHAR(60),
    industry        VARCHAR(120),
    status          VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    notes           TEXT,
    created_by      UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_client_name ON ap_clients (tenant_id, lower(name));

CREATE TABLE IF NOT EXISTS ap_client_entities (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    client_id        UUID NOT NULL REFERENCES ap_clients (id) ON DELETE CASCADE,
    name             VARCHAR(200) NOT NULL,
    registration_no  VARCHAR(60),
    entity_type      VARCHAR(20) NOT NULL DEFAULT 'COMPANY' CHECK (entity_type IN ('COMPANY','TRUST','NPO','PARTNERSHIP','SOLE_PROPRIETOR','OTHER')),
    country          VARCHAR(2) NOT NULL DEFAULT 'ZA',
    currency         VARCHAR(3) NOT NULL DEFAULT 'ZAR',
    parent_entity_id UUID REFERENCES ap_client_entities (id),
    active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_entity_name ON ap_client_entities (client_id, lower(name));
CREATE INDEX IF NOT EXISTS idx_ap_entities_client ON ap_client_entities (tenant_id, client_id);

CREATE TABLE IF NOT EXISTS ap_client_contacts (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    client_id  UUID NOT NULL REFERENCES ap_clients (id) ON DELETE CASCADE,
    name       VARCHAR(200) NOT NULL,
    email      VARCHAR(255),
    phone      VARCHAR(50),
    job_title  VARCHAR(120),
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_contact_primary ON ap_client_contacts (client_id) WHERE is_primary;
CREATE INDEX IF NOT EXISTS idx_ap_contacts_client ON ap_client_contacts (tenant_id, client_id);
