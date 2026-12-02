-- Starting roles for Creative Studio.
--
-- role_templates / role_template_permissions are the definitions, kept apart from the permissions table. A template is a
-- starting configuration, not a system role: each company gets its own ordinary role (a copy), which it can rename, clone,
-- edit or delete. Nothing here is ever applied to a company's role again once it has been created.
--
-- tenant_role_template_seeds remembers that a company has been offered a template, so a role the company deleted or
-- renamed is never put back by a later deployment. role_id is cleared when the role is deleted.
--
-- Nobody is given any of these roles by this migration: no user_roles rows are written.
CREATE TABLE role_templates (
    template_key  VARCHAR(60)  NOT NULL,
    role_name     VARCHAR(100) NOT NULL,
    description   VARCHAR(255),
    module_key    VARCHAR(40),
    sort_order    INT          NOT NULL DEFAULT 0,
    CONSTRAINT pk_role_templates PRIMARY KEY (template_key)
);

CREATE TABLE role_template_permissions (
    template_key     VARCHAR(60)  NOT NULL REFERENCES role_templates(template_key) ON DELETE CASCADE,
    permission_name  VARCHAR(100) NOT NULL,
    CONSTRAINT pk_role_template_permissions PRIMARY KEY (template_key, permission_name)
);

CREATE TABLE tenant_role_template_seeds (
    tenant_id     UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    template_key  VARCHAR(60)  NOT NULL,
    role_id       UUID         REFERENCES roles(id) ON DELETE SET NULL,
    outcome       VARCHAR(20)  NOT NULL CHECK (outcome IN ('CREATED', 'NAME_TAKEN')),
    seeded_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_tenant_role_template_seeds PRIMARY KEY (tenant_id, template_key)
);

INSERT INTO role_templates (template_key, role_name, description, module_key, sort_order) VALUES
    ('creative.producer',       'PRODUCER',       'Creative Studio starting role: project coordination, timelines, assignments, proofs and deliveries', 'creative', 1),
    ('creative.finance',        'FINANCE',        'Creative Studio starting role: quotes, invoice references, costs, budgets and financial reports',    'creative', 2),
    ('creative.client-service', 'CLIENT-SERVICE', 'Creative Studio starting role: client communication, briefs, feedback, revisions and project updates', 'creative', 3);

INSERT INTO role_template_permissions (template_key, permission_name) VALUES
    ('creative.producer',       'CREATIVE_READ'),
    ('creative.producer',       'CREATIVE_MANAGE'),
    ('creative.producer',       'CUSTOMER_READ'),
    ('creative.finance',        'CREATIVE_READ'),
    ('creative.finance',        'CREATIVE_FINANCE'),
    ('creative.finance',        'INVOICE_READ'),
    ('creative.finance',        'CUSTOMER_READ'),
    ('creative.finance',        'REPORT_VIEW'),
    ('creative.client-service', 'CREATIVE_READ'),
    ('creative.client-service', 'CREATIVE_MANAGE'),
    ('creative.client-service', 'CUSTOMER_READ');

-- Give every existing company its three roles, unless it already has a role of that name (which is left exactly as it is).
-- A permission that does not exist in this database is simply left out of the copy.
DO $$
DECLARE
    t      RECORD;
    rt     RECORD;
    new_id UUID;
BEGIN
    FOR t IN SELECT id FROM tenants LOOP
        FOR rt IN SELECT * FROM role_templates ORDER BY sort_order LOOP
            IF EXISTS (SELECT 1 FROM roles r WHERE r.tenant_id = t.id AND r.name = rt.role_name) THEN
                INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome)
                VALUES (t.id, rt.template_key, NULL, 'NAME_TAKEN')
                ON CONFLICT DO NOTHING;
            ELSE
                new_id := gen_random_uuid();
                INSERT INTO roles (id, tenant_id, name, description) VALUES (new_id, t.id, rt.role_name, rt.description);
                INSERT INTO role_permissions (role_id, permission_id)
                SELECT new_id, p.id
                FROM role_template_permissions rtp
                JOIN permissions p ON p.name = rtp.permission_name
                WHERE rtp.template_key = rt.template_key;
                INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome)
                VALUES (t.id, rt.template_key, new_id, 'CREATED')
                ON CONFLICT DO NOTHING;
            END IF;
        END LOOP;
    END LOOP;
END $$;
