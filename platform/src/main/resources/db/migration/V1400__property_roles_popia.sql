-- PR-8: finer property permissions, role templates, property scoping, approvals, POPIA.
-- Safe to run twice. Nobody loses access: everyone who could MANAGE keeps the new working permissions.

-- 1. New permissions ---------------------------------------------------------------------------------------------
DO $$
BEGIN
    -- First run only: existing holders keep working exactly as before (MANAGE holders get SETUP/LEASE/FINANCE, ADMIN holders get APPROVE/POPIA).
    -- A second run must not widen the starting roles created below.
    IF NOT EXISTS (SELECT 1 FROM permissions WHERE name = 'PROPERTY_SETUP') THEN
        INSERT INTO permissions (id, name, description) VALUES
            (gen_random_uuid(), 'PROPERTY_SETUP',   'Property: add and change properties, units and settings'),
            (gen_random_uuid(), 'PROPERTY_LEASE',   'Property: create and change leases, send notices, handle inspections and maintenance'),
            (gen_random_uuid(), 'PROPERTY_FINANCE', 'Property: bill, receive money, credit, reverse and settle deposits'),
            (gen_random_uuid(), 'PROPERTY_APPROVE', 'Property: approve rent changes, waivers and refunds raised by someone else'),
            (gen_random_uuid(), 'PROPERTY_POPIA',   'Property: export tenant personal data, see the export log, run retention');
        INSERT INTO role_permissions (role_id, permission_id)
        SELECT rp.role_id, np.id FROM role_permissions rp
          JOIN permissions op ON op.id = rp.permission_id AND op.name = 'PROPERTY_MANAGE'
          JOIN permissions np ON np.name IN ('PROPERTY_SETUP','PROPERTY_LEASE','PROPERTY_FINANCE')
        ON CONFLICT DO NOTHING;
        INSERT INTO role_permissions (role_id, permission_id)
        SELECT rp.role_id, np.id FROM role_permissions rp
          JOIN permissions op ON op.id = rp.permission_id AND op.name = 'PROPERTY_ADMIN'
          JOIN permissions np ON np.name IN ('PROPERTY_APPROVE','PROPERTY_POPIA')
        ON CONFLICT DO NOTHING;
    END IF;
END $$;

UPDATE permissions SET module_key = 'property', resource = NULL,
       verb = CASE name WHEN 'PROPERTY_SETUP' THEN 'SETUP' WHEN 'PROPERTY_LEASE' THEN 'LEASE' WHEN 'PROPERTY_FINANCE' THEN 'FINANCE'
                        WHEN 'PROPERTY_APPROVE' THEN 'APPROVE' ELSE 'POPIA' END,
       sensitivity = CASE WHEN name IN ('PROPERTY_FINANCE','PROPERTY_APPROVE') THEN 'FINANCIAL' ELSE 'SENSITIVE' END,
       requires_second_person = (name = 'PROPERTY_APPROVE'),
       grantable_by = CASE WHEN name IN ('PROPERTY_APPROVE','PROPERTY_POPIA') THEN 'MODULE_ADMIN' ELSE 'ADMIN' END
 WHERE name IN ('PROPERTY_SETUP','PROPERTY_LEASE','PROPERTY_FINANCE','PROPERTY_APPROVE','PROPERTY_POPIA');

-- 2. Starting roles ----------------------------------------------------------------------------------------------
INSERT INTO role_templates (template_key, role_name, description, module_key, sort_order) VALUES
    ('property.agent',   'PROPERTY-AGENT',   'Property starting role: leases, notices, inspections and maintenance. No money.', 'property', 1),
    ('property.finance', 'PROPERTY-FINANCE', 'Property starting role: billing, receipts, credits, deposits and arrears. No lease changes.', 'property', 2),
    ('property.manager', 'PROPERTY-MANAGER', 'Property starting role: everything except settings of approvals and POPIA.', 'property', 3)
ON CONFLICT (template_key) DO NOTHING;

INSERT INTO role_template_permissions (template_key, permission_name) VALUES
    ('property.agent',   'PROPERTY_READ'), ('property.agent', 'PROPERTY_LEASE'), ('property.agent', 'PROPERTY_MANAGE'),
    ('property.finance', 'PROPERTY_READ'), ('property.finance', 'PROPERTY_FINANCE'), ('property.finance', 'PROPERTY_MANAGE'),
    ('property.manager', 'PROPERTY_READ'), ('property.manager', 'PROPERTY_LEASE'), ('property.manager', 'PROPERTY_FINANCE'),
    ('property.manager', 'PROPERTY_SETUP'), ('property.manager', 'PROPERTY_MANAGE'), ('property.manager', 'PROPERTY_APPROVE')
ON CONFLICT DO NOTHING;

DO $$
DECLARE t RECORD; rt RECORD; new_id UUID;
BEGIN
    FOR t IN SELECT id FROM tenants LOOP
        FOR rt IN SELECT * FROM role_templates WHERE template_key LIKE 'property.%' ORDER BY sort_order LOOP
            IF EXISTS (SELECT 1 FROM tenant_role_template_seeds s WHERE s.tenant_id = t.id AND s.template_key = rt.template_key) THEN
                CONTINUE;
            END IF;
            IF EXISTS (SELECT 1 FROM roles r WHERE r.tenant_id = t.id AND r.name = rt.role_name) THEN
                INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome) VALUES (t.id, rt.template_key, NULL, 'NAME_TAKEN');
            ELSE
                new_id := gen_random_uuid();
                INSERT INTO roles (id, tenant_id, name, description) VALUES (new_id, t.id, rt.role_name, rt.description);
                INSERT INTO role_permissions (role_id, permission_id)
                SELECT new_id, p.id FROM role_template_permissions rtp JOIN permissions p ON p.name = rtp.permission_name
                 WHERE rtp.template_key = rt.template_key;
                INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome) VALUES (t.id, rt.template_key, new_id, 'CREATED');
            END IF;
        END LOOP;
    END LOOP;
END $$;

-- 3. Property scoping: a user with rows here sees only those properties. No rows = all properties. ----------------
CREATE TABLE IF NOT EXISTS property_user_scope (
    tenant_id   UUID NOT NULL,
    user_id     UUID NOT NULL,
    property_id UUID NOT NULL,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, user_id, property_id)
);

-- 4. Approvals ----------------------------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS property_governance_settings (
    tenant_id            UUID PRIMARY KEY,
    approve_waiver_over  NUMERIC(14,2),          -- credits above this need a second person; null = off
    approve_refund_over  NUMERIC(14,2),          -- deposit settlements refunding more than this; null = off
    approve_rent_change  BOOLEAN NOT NULL DEFAULT FALSE,
    retention_years      INT NOT NULL DEFAULT 5 CHECK (retention_years BETWEEN 1 AND 30),
    updated_at           TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS property_approvals (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL,
    kind         VARCHAR(20) NOT NULL CHECK (kind IN ('WAIVER','REFUND','RENT_CHANGE')),
    lease_id     UUID NOT NULL,
    summary      VARCHAR(300) NOT NULL,
    amount       NUMERIC(14,2),
    payload      TEXT NOT NULL,
    status       VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED','FAILED')),
    requested_by UUID NOT NULL,
    requested_at TIMESTAMP NOT NULL DEFAULT NOW(),
    decided_by   UUID,
    decided_at   TIMESTAMP,
    decision_note VARCHAR(300)
);
CREATE INDEX IF NOT EXISTS idx_prop_approvals_tenant ON property_approvals (tenant_id, status, requested_at DESC);

-- 5. POPIA --------------------------------------------------------------------------------------------------------
ALTER TABLE leases ALTER COLUMN lessee_id_number TYPE TEXT;           -- room for the encrypted form
ALTER TABLE leases ADD COLUMN IF NOT EXISTS anonymised_at TIMESTAMP;

CREATE TABLE IF NOT EXISTS property_consents (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL,
    lease_id     UUID NOT NULL,
    purpose      VARCHAR(30) NOT NULL CHECK (purpose IN ('PROCESSING','MARKETING','CREDIT_CHECK')),
    given        BOOLEAN NOT NULL,
    source       VARCHAR(30) NOT NULL,
    recorded_by  UUID,
    recorded_at  TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_prop_consents_lease ON property_consents (tenant_id, lease_id, purpose, recorded_at DESC);

CREATE TABLE IF NOT EXISTS property_data_exports (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    kind        VARCHAR(30) NOT NULL,
    lease_id    UUID,
    by_user     UUID,
    at          TIMESTAMP NOT NULL DEFAULT NOW(),
    note        VARCHAR(300)
);
CREATE INDEX IF NOT EXISTS idx_prop_exports_tenant ON property_data_exports (tenant_id, at DESC);
