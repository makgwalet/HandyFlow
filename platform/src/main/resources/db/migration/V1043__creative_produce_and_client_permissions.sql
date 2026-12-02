-- V1043: CREATIVE_MANAGE did everything that was not money. Two narrower permissions split it by the work people do:
--   CREATIVE_PRODUCE  running a job: jobs, plan and tasks, proofs, deliveries, assets and templates.
--   CREATIVE_CLIENT   client-facing work: enquiries and briefs.
-- Sharing between them: feedback on proofs, change requests, the client page, sending proofs for approval, logging time.
-- Quotes and invoices from a job also open to CREATIVE_FINANCE.
--
-- CREATIVE_MANAGE still opens everything it did, so no existing role loses access and none is given the new permissions.
-- The ADMIN role of each company gets both. The PRODUCER and CLIENT-SERVICE starting roles (V1042) are moved onto them
-- only where they are still exactly as they were seeded and nobody holds them. Anything a company changed is left alone.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'CREATIVE_PRODUCE', 'Run creative jobs: plan, tasks, proofs, deliveries, assets and templates',
        false, 'creative', NULL, 'PRODUCE', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'CREATIVE_CLIENT', 'Client-facing creative work: enquiries and briefs, feedback and change requests',
        false, 'creative', NULL, 'CLIENT', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name IN ('CREATIVE_PRODUCE', 'CREATIVE_CLIENT')
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

-- Definitions for companies registered from now on.
DELETE FROM role_template_permissions WHERE template_key = 'creative.producer' AND permission_name = 'CREATIVE_MANAGE';
INSERT INTO role_template_permissions (template_key, permission_name) VALUES ('creative.producer', 'CREATIVE_PRODUCE') ON CONFLICT DO NOTHING;
DELETE FROM role_template_permissions WHERE template_key = 'creative.client-service' AND permission_name = 'CREATIVE_MANAGE';
INSERT INTO role_template_permissions (template_key, permission_name) VALUES ('creative.client-service', 'CREATIVE_CLIENT') ON CONFLICT DO NOTHING;

-- Starting roles still exactly as seeded (CREATIVE_READ, CREATIVE_MANAGE, CUSTOMER_READ) and held by nobody.
DO $$
DECLARE
    s       RECORD;
    new_perm TEXT;
    perm_id  UUID;
BEGIN
    FOR s IN
        SELECT sd.role_id, sd.template_key
        FROM tenant_role_template_seeds sd
        WHERE sd.outcome = 'CREATED' AND sd.role_id IS NOT NULL
          AND sd.template_key IN ('creative.producer', 'creative.client-service')
          AND NOT EXISTS (SELECT 1 FROM user_roles ur WHERE ur.role_id = sd.role_id)
          AND NOT EXISTS (SELECT 1 FROM user_invitations ui WHERE ui.role_id = sd.role_id)
          AND (SELECT string_agg(p.name, ',' ORDER BY p.name)
               FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id
               WHERE rp.role_id = sd.role_id) = 'CREATIVE_MANAGE,CREATIVE_READ,CUSTOMER_READ'
    LOOP
        new_perm := CASE s.template_key WHEN 'creative.producer' THEN 'CREATIVE_PRODUCE' ELSE 'CREATIVE_CLIENT' END;
        SELECT id INTO perm_id FROM permissions WHERE name = new_perm;
        DELETE FROM role_permissions WHERE role_id = s.role_id
          AND permission_id = (SELECT id FROM permissions WHERE name = 'CREATIVE_MANAGE');
        INSERT INTO role_permissions (role_id, permission_id) VALUES (s.role_id, perm_id) ON CONFLICT DO NOTHING;
    END LOOP;
END $$;
