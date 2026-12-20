-- V1427__insurance_roles_scope.sql
-- INS-6: finer Insurance permissions, starting roles, per-user limits by type of cover, and the claim-settlement check setting.
-- Safe to run twice. Nobody loses access: the three original permissions keep working, and their holders get the matching new ones.

-- 1. New permissions ---------------------------------------------------------------------------------------------
DO $$
BEGIN
    -- First run only, so a second run never widens anyone's access.
    IF NOT EXISTS (SELECT 1 FROM permissions WHERE name = 'INSURANCE_POLICY_READ') THEN
        INSERT INTO permissions (id, name, description) VALUES
            (gen_random_uuid(), 'INSURANCE_POLICY_READ',           'Insurance: see policies, cover gaps and the overview'),
            (gen_random_uuid(), 'INSURANCE_POLICY_MANAGE',         'Insurance: add, change, renew and cancel policies, items and contacts'),
            (gen_random_uuid(), 'INSURANCE_DOCUMENT_MANAGE',       'Insurance: add and remove policy documents'),
            (gen_random_uuid(), 'INSURANCE_CLAIM_READ',            'Insurance: see claims'),
            (gen_random_uuid(), 'INSURANCE_CLAIM_MANAGE',          'Insurance: report and work claims'),
            (gen_random_uuid(), 'INSURANCE_CLAIM_SETTLE_APPROVE',  'Insurance: settle a claim when a second person is required'),
            (gen_random_uuid(), 'INSURANCE_PREMIUM_READ',          'Insurance: see the premium calendar'),
            (gen_random_uuid(), 'INSURANCE_PREMIUM_MANAGE',        'Insurance: record premium payments'),
            (gen_random_uuid(), 'INSURANCE_EXPORT',                'Insurance: export premium data'),
            (gen_random_uuid(), 'INSURANCE_AUDIT_READ',            'Insurance: read-only view of policies, claims and premiums, for auditors');
        -- Original READ: policies only (claims and premiums are more sensitive and were never part of it).
        INSERT INTO role_permissions (role_id, permission_id)
        SELECT rp.role_id, np.id FROM role_permissions rp
          JOIN permissions op ON op.id = rp.permission_id AND op.name = 'INSURANCE_READ'
          JOIN permissions np ON np.name = 'INSURANCE_POLICY_READ'
        ON CONFLICT DO NOTHING;
        -- Original MANAGE and ADMIN: everything they could do before.
        INSERT INTO role_permissions (role_id, permission_id)
        SELECT rp.role_id, np.id FROM role_permissions rp
          JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('INSURANCE_MANAGE', 'INSURANCE_ADMIN')
          JOIN permissions np ON np.name IN ('INSURANCE_POLICY_READ','INSURANCE_POLICY_MANAGE','INSURANCE_DOCUMENT_MANAGE','INSURANCE_CLAIM_READ','INSURANCE_CLAIM_MANAGE',
                                             'INSURANCE_PREMIUM_READ','INSURANCE_PREMIUM_MANAGE','INSURANCE_EXPORT')
        ON CONFLICT DO NOTHING;
        -- Original ADMIN: can also settle claims for a second person.
        INSERT INTO role_permissions (role_id, permission_id)
        SELECT rp.role_id, np.id FROM role_permissions rp
          JOIN permissions op ON op.id = rp.permission_id AND op.name = 'INSURANCE_ADMIN'
          JOIN permissions np ON np.name = 'INSURANCE_CLAIM_SETTLE_APPROVE'
        ON CONFLICT DO NOTHING;
    END IF;
END $$;

UPDATE permissions SET module_key = 'insurance',
       sensitivity = CASE WHEN name IN ('INSURANCE_CLAIM_SETTLE_APPROVE','INSURANCE_PREMIUM_MANAGE','INSURANCE_EXPORT') THEN 'FINANCIAL' ELSE 'SENSITIVE' END,
       requires_second_person = (name = 'INSURANCE_CLAIM_SETTLE_APPROVE'),
       grantable_by = CASE WHEN name = 'INSURANCE_CLAIM_SETTLE_APPROVE' THEN 'MODULE_ADMIN' ELSE 'ADMIN' END
 WHERE name IN ('INSURANCE_POLICY_READ','INSURANCE_POLICY_MANAGE','INSURANCE_DOCUMENT_MANAGE','INSURANCE_CLAIM_READ','INSURANCE_CLAIM_MANAGE','INSURANCE_CLAIM_SETTLE_APPROVE',
                'INSURANCE_PREMIUM_READ','INSURANCE_PREMIUM_MANAGE','INSURANCE_EXPORT','INSURANCE_AUDIT_READ');

-- 2. Starting roles ----------------------------------------------------------------------------------------------
INSERT INTO role_templates (template_key, role_name, description, module_key, sort_order) VALUES
    ('insurance.viewer',   'INSURANCE-VIEWER',   'Insurance starting role: see policies only.', 'insurance', 1),
    ('insurance.admin',    'INSURANCE-ADMIN',    'Insurance starting role: manage policies and their documents. No claims or premiums.', 'insurance', 2),
    ('insurance.claims',   'INSURANCE-CLAIMS',   'Insurance starting role: report and work claims.', 'insurance', 3),
    ('insurance.approver', 'INSURANCE-APPROVER', 'Insurance starting role: see claims and settle them when a second person is required.', 'insurance', 4),
    ('insurance.finance',  'INSURANCE-FINANCE',  'Insurance starting role: premium calendar, payments and export.', 'insurance', 5),
    ('insurance.auditor',  'INSURANCE-AUDITOR',  'Insurance starting role: read-only view of everything, with export.', 'insurance', 6)
ON CONFLICT (template_key) DO NOTHING;

INSERT INTO role_template_permissions (template_key, permission_name) VALUES
    ('insurance.viewer',   'INSURANCE_POLICY_READ'),
    ('insurance.admin',    'INSURANCE_POLICY_READ'),   ('insurance.admin',  'INSURANCE_POLICY_MANAGE'), ('insurance.admin', 'INSURANCE_DOCUMENT_MANAGE'),
    ('insurance.claims',   'INSURANCE_POLICY_READ'),   ('insurance.claims', 'INSURANCE_CLAIM_READ'),    ('insurance.claims', 'INSURANCE_CLAIM_MANAGE'),
    ('insurance.approver', 'INSURANCE_POLICY_READ'),   ('insurance.approver', 'INSURANCE_CLAIM_READ'),  ('insurance.approver', 'INSURANCE_CLAIM_SETTLE_APPROVE'),
    ('insurance.finance',  'INSURANCE_POLICY_READ'),   ('insurance.finance', 'INSURANCE_PREMIUM_READ'), ('insurance.finance', 'INSURANCE_PREMIUM_MANAGE'), ('insurance.finance', 'INSURANCE_EXPORT'),
    ('insurance.auditor',  'INSURANCE_AUDIT_READ'),    ('insurance.auditor', 'INSURANCE_EXPORT')
ON CONFLICT DO NOTHING;

DO $$
DECLARE t RECORD; rt RECORD; new_id UUID;
BEGIN
    FOR t IN SELECT id FROM tenants LOOP
        FOR rt IN SELECT * FROM role_templates WHERE template_key LIKE 'insurance.%' ORDER BY sort_order LOOP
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

-- 3. Limits by type of cover: a user with rows here sees only those types of cover. No rows = all. -------------
CREATE TABLE IF NOT EXISTS ins_user_scope (
    tenant_id        UUID NOT NULL,
    user_id          UUID NOT NULL,
    line_of_business VARCHAR(20) NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, user_id, line_of_business),
    CONSTRAINT ck_ins_scope_line CHECK (line_of_business IN ('MOTOR', 'PROPERTY', 'EQUIPMENT', 'LIABILITY', 'OTHER'))
);

-- 4. Settings: second-person check when settling a claim. Off by default so a small business is never blocked. ---
CREATE TABLE IF NOT EXISTS ins_settings (
    tenant_id                UUID PRIMARY KEY,
    separate_settlement      BOOLEAN NOT NULL DEFAULT FALSE,
    settlement_approval_over NUMERIC(15,2),                  -- null = every settlement; otherwise only amounts above this
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ins_settings_over CHECK (settlement_approval_over IS NULL OR settlement_approval_over >= 0)
);
