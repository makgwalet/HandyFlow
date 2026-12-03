-- V1093: a structured FICA risk profile per client: business type, country, purpose of the relationship, source of funds,
-- beneficial owners confirmed, and a politically exposed person (PEP) check for each linked person (V1086 links).
-- This records facts and flags what needs a person's judgement. It never changes a risk rating, blocks anything or
-- decides who is high risk. Whether the practice is an accountable institution is recorded as "unknown" until someone
-- confirms it. PEP data is sensitive, so it has its own permissions, given only to roles that already hold ACCOUNTANT_FICA_APPROVE.
-- Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ACCOUNTANT_FICA_PROFILE_READ',  'See a client''s FICA risk profile, including PEP checks on linked people'),
    (gen_random_uuid(), 'ACCOUNTANT_FICA_PROFILE_WRITE', 'Record and review a client''s FICA risk profile and PEP checks')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('ACCOUNTANT_FICA_PROFILE_READ',  'accountant', 'fica_profile', 'READ',  'SENSITIVE', false, 'ADMIN'),
    ('ACCOUNTANT_FICA_PROFILE_WRITE', 'accountant', 'fica_profile', 'WRITE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_FICA_APPROVE'
  JOIN permissions np ON np.name IN ('ACCOUNTANT_FICA_PROFILE_READ', 'ACCOUNTANT_FICA_PROFILE_WRITE')
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS acc_fica_settings (
    tenant_id              UUID PRIMARY KEY,
    accountable_institution BOOLEAN,            -- NULL = not yet confirmed
    confirmed_by           UUID,
    confirmed_at           TIMESTAMPTZ,
    note                   VARCHAR(500)
);

CREATE TABLE IF NOT EXISTS acc_fica_profiles (
    client_id              UUID PRIMARY KEY REFERENCES acc_clients (id) ON DELETE CASCADE,
    tenant_id              UUID NOT NULL,
    business_type          VARCHAR(120),
    country_code           CHAR(2),
    relationship_purpose   VARCHAR(300),
    source_of_funds        VARCHAR(300),
    owners_confirmed       BOOLEAN NOT NULL DEFAULT false,
    screening_note         VARCHAR(500),
    reviewed_by            UUID,
    reviewed_at            TIMESTAMPTZ,
    next_review_due        DATE,
    updated_by             UUID,
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_fica_profiles_tenant ON acc_fica_profiles (tenant_id, next_review_due);

CREATE TABLE IF NOT EXISTS acc_fica_person_checks (
    link_id        UUID PRIMARY KEY REFERENCES acc_client_links (id) ON DELETE CASCADE,
    tenant_id      UUID NOT NULL,
    client_id      UUID NOT NULL REFERENCES acc_clients (id) ON DELETE CASCADE,
    pep_status     VARCHAR(20) NOT NULL CHECK (pep_status IN ('NOT_PEP', 'DOMESTIC_PEP', 'FOREIGN_PEP', 'FAMILY_OR_ASSOCIATE', 'UNKNOWN')),
    check_method   VARCHAR(20) CHECK (check_method IN ('CLIENT_DECLARATION', 'PUBLIC_SOURCES', 'SCREENING_SERVICE', 'OTHER')),
    checked_on     DATE,
    note           VARCHAR(500),
    checked_by     UUID,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_fica_person_checks_client ON acc_fica_person_checks (tenant_id, client_id);

-- History of every change, kept as it was. Nothing here is edited or deleted by the application.
CREATE TABLE IF NOT EXISTS acc_fica_profile_events (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    client_id   UUID NOT NULL REFERENCES acc_clients (id) ON DELETE CASCADE,
    link_id     UUID,
    action      VARCHAR(20) NOT NULL CHECK (action IN ('PROFILE_SAVED', 'PERSON_CHECKED', 'REVIEWED')),
    detail      VARCHAR(600) NOT NULL,
    actor_id    UUID,
    at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_fica_profile_events_client ON acc_fica_profile_events (tenant_id, client_id, at DESC);
