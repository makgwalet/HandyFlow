-- V1362: split AGRICULTURE_MANAGE (change routes) and the change routes of AGRICULTURE_FINANCE into narrower permissions.
-- Same method as V1361. Design and route table: docs/agriculture/AGRICULTURE-PERMISSION-AND-FARM-SCOPE-PROPOSAL-2026-12-17.md.
--
-- Nothing changes in what people can do on the day this runs: every role that held AGRICULTURE_MANAGE gets the seven
-- MANAGE-derived permissions, and every role that held AGRICULTURE_FINANCE gets COST_MANAGE and SALES_MANAGE. Owners can then
-- take them away role by role. Reads (AGRICULTURE_READ, the AGRICULTURE_FINANCE reads) and deletes (AGRICULTURE_ADMIN) are unchanged.
--   from MANAGE:  LIVESTOCK_MANAGE, CROP_MANAGE, FARM_SETUP_MANAGE, INVENTORY_MANAGE, COMPLIANCE_MANAGE
--   from FINANCE: COST_MANAGE, SALES_MANAGE
--   AGRICULTURE_CAPTURE: also accepted by 17 field-recording routes (weights, health events, movements, mortality, feed,
--   evidence, scouting, input applications, harvest records). It is NOT granted to anyone here: every MANAGE holder already has
--   the area permission those routes accept, so no one loses anything. Give it to field-worker roles that should record but not edit.
--
-- A role that holds a write permission still needs AGRICULTURE_READ to open the screens. Roles with a new permission have their
-- tenant's token version raised (V591) so people sign in again once. Running the script a second time grants nothing and bumps nothing.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'AGRICULTURE_LIVESTOCK_MANAGE',  'Animals, groups, tags, imports, health, breeding and movement records',     false, 'agriculture', 'livestock',  'MANAGE',  'NORMAL',    false, 'ADMIN'),
    (gen_random_uuid(), 'AGRICULTURE_CROP_MANAGE',       'Crop cycles, seasons, scouting, input applications and harvest records',    false, 'agriculture', 'crop',       'MANAGE',  'NORMAL',    false, 'ADMIN'),
    (gen_random_uuid(), 'AGRICULTURE_FARM_SETUP_MANAGE', 'Farms, production areas, enterprises, species and crop types',               false, 'agriculture', 'farm-setup', 'MANAGE',  'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'AGRICULTURE_INVENTORY_MANAGE',  'Farm inventory, stock import and usual suppliers',                          false, 'agriculture', 'inventory',  'MANAGE',  'NORMAL',    false, 'ADMIN'),
    (gen_random_uuid(), 'AGRICULTURE_COMPLIANCE_MANAGE', 'Brand marks and compliance records',                                       false, 'agriculture', 'compliance', 'MANAGE',  'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'AGRICULTURE_COST_MANAGE',       'Record and reverse costs, labour and equipment and fuel allocations; finance settings', false, 'agriculture', 'cost', 'MANAGE', 'FINANCIAL', false, 'ADMIN'),
    (gen_random_uuid(), 'AGRICULTURE_SALES_MANAGE',      'Allocate and remove sales to farms and enterprises',                        false, 'agriculture', 'sales',      'MANAGE',  'FINANCIAL', false, 'ADMIN'),
    (gen_random_uuid(), 'AGRICULTURE_CAPTURE',           'Field recording only: weights, health, movements, mortality, feed, scouting, harvest, evidence', false, 'agriculture', 'capture', 'CAPTURE', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

-- (new permission, the permission whose holders get it). AGRICULTURE_CAPTURE is deliberately absent.
WITH source(new_name, old_name) AS (
    VALUES
        ('AGRICULTURE_LIVESTOCK_MANAGE',  'AGRICULTURE_MANAGE'),
        ('AGRICULTURE_CROP_MANAGE',       'AGRICULTURE_MANAGE'),
        ('AGRICULTURE_FARM_SETUP_MANAGE', 'AGRICULTURE_MANAGE'),
        ('AGRICULTURE_INVENTORY_MANAGE',  'AGRICULTURE_MANAGE'),
        ('AGRICULTURE_COMPLIANCE_MANAGE', 'AGRICULTURE_MANAGE'),
        ('AGRICULTURE_COST_MANAGE',       'AGRICULTURE_FINANCE'),
        ('AGRICULTURE_SALES_MANAGE',      'AGRICULTURE_FINANCE')
),
wanted AS (
    SELECT DISTINCT rp.role_id, np.id AS permission_id
    FROM source s
    JOIN permissions old ON old.name = s.old_name
    JOIN role_permissions rp ON rp.permission_id = old.id
    JOIN permissions np ON np.name = s.new_name
),
granted AS (
    INSERT INTO role_permissions (role_id, permission_id)
    SELECT w.role_id, w.permission_id
    FROM wanted w
    WHERE NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = w.role_id AND x.permission_id = w.permission_id)
    RETURNING role_id
)
UPDATE tenants t
SET token_version = t.token_version + 1
WHERE t.id IN (SELECT r.tenant_id FROM roles r WHERE r.id IN (SELECT role_id FROM granted));
