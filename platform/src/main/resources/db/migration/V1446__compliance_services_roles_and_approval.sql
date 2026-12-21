-- V1446__compliance_services_roles_and_approval.sql
-- CS-03: starting roles for Compliance Services, a manager-level approval permission, and a tenant setting for strict approval.
-- Safe to run twice. Nobody loses access: ADMIN keeps approving everything and also gets the new permission.

-- 1. Manager-level approval permission ---------------------------------------------------------------------------
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM permissions WHERE name = 'COMPLIANCE_SERVICES_APPROVE_LEVEL1') THEN
        INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by) VALUES
            (gen_random_uuid(), 'COMPLIANCE_SERVICES_APPROVE_LEVEL1',
             'Compliance Services: approve quotes whose discount needs a manager (up to the manager limit). Discounts above it still need the practice owner',
             false, 'complianceservices', 'quotes', 'APPROVE', 'FINANCIAL', false, 'ADMIN');
    END IF;
END $$;

INSERT INTO role_permissions (role_id, permission_id)
SELECT rp.role_id, np.id FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name = 'COMPLIANCE_SERVICES_ADMIN'
  JOIN permissions np ON np.name = 'COMPLIANCE_SERVICES_APPROVE_LEVEL1'
ON CONFLICT DO NOTHING;

-- 2. Strict approval setting (off: a sole practitioner may still approve their own work with a written reason) -----
CREATE TABLE IF NOT EXISTS compliance_approval_settings (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL UNIQUE,
    strict_self_approval BOOLEAN NOT NULL DEFAULT FALSE,
    updated_by           UUID,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    version              BIGINT
);

-- 3. Starting roles -----------------------------------------------------------------------------------------------
-- Consultant and Manager hold COMPLIANCE_SERVICES_MANAGE, which still covers billing, quotes, providers and the rest until MANAGE is split.
INSERT INTO role_templates (template_key, role_name, description, module_key, sort_order) VALUES
    ('cs.practice-owner', 'CS-PRACTICE-OWNER', 'Compliance Services starting role: everything, including approvals at every level, deleting, importing and profitability.', 'complianceservices', 1),
    ('cs.manager',        'CS-MANAGER',        'Compliance Services starting role: runs the practice day to day and approves quotes with discounts up to the manager limit. Cannot delete, import or see profitability.', 'complianceservices', 2),
    ('cs.consultant',     'CS-CONSULTANT',     'Compliance Services starting role: works on clients, deadlines, documents and quotes. Cannot approve.', 'complianceservices', 3),
    ('cs.billing-clerk',  'CS-BILLING-CLERK',  'Compliance Services starting role: agreements and billing only, plus viewing.', 'complianceservices', 4),
    ('cs.reviewer',       'CS-REVIEWER',       'Compliance Services starting role: carries out quality reviews of work, plus viewing.', 'complianceservices', 5),
    ('cs.read-only',      'CS-READ-ONLY',      'Compliance Services starting role: can look at everything the module shows to staff, and change nothing.', 'complianceservices', 6)
ON CONFLICT (template_key) DO NOTHING;

INSERT INTO role_template_permissions (template_key, permission_name) VALUES
    ('cs.practice-owner', 'COMPLIANCE_SERVICES_ADMIN'),
    ('cs.manager',        'COMPLIANCE_SERVICES_READ'), ('cs.manager', 'COMPLIANCE_SERVICES_MANAGE'), ('cs.manager', 'COMPLIANCE_SERVICES_APPROVE_LEVEL1'),
    ('cs.consultant',     'COMPLIANCE_SERVICES_READ'), ('cs.consultant', 'COMPLIANCE_SERVICES_MANAGE'),
    ('cs.billing-clerk',  'COMPLIANCE_SERVICES_READ'), ('cs.billing-clerk', 'COMPLIANCE_SERVICES_BILLING_MANAGE'),
    ('cs.reviewer',       'COMPLIANCE_SERVICES_READ'), ('cs.reviewer', 'COMPLIANCE_SERVICES_QUALITY_MANAGE'),
    ('cs.read-only',      'COMPLIANCE_SERVICES_READ')
ON CONFLICT DO NOTHING;

DO $$
DECLARE t RECORD; rt RECORD; new_id UUID;
BEGIN
    FOR t IN SELECT id FROM tenants LOOP
        FOR rt IN SELECT * FROM role_templates WHERE template_key LIKE 'cs.%' ORDER BY sort_order LOOP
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
