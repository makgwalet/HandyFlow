-- Bookings: narrower permissions, an own-diary permission, a login link on each staff member, and starting roles.
--
-- BOOKINGS_MANAGE did everything that was not deleting: front-desk work AND set-up. Two narrower permissions split it:
--   BOOKINGS_BOOK   taking bookings: create, confirm, move, cancel, start, complete, no-show.
--   BOOKINGS_SETUP  setting the business up: services, staff, working hours, time off, which person does which service.
--   BOOKINGS_OWN    a practitioner: sees and works only the bookings of the staff member their login is linked to.
-- BOOKINGS_MANAGE still opens everything it did, so no existing role loses access and none is given the new permissions.
-- The ADMIN role of each company gets BOOK and SETUP. Starting roles are offered to companies that have the module.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'BOOKINGS_BOOK', 'Take bookings: create, confirm, move, cancel, start, complete, no-show',
        false, 'bookings', NULL, 'BOOK', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'BOOKINGS_SETUP', 'Set up bookings: services, staff, working hours, time off',
        false, 'bookings', NULL, 'SETUP', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'BOOKINGS_OWN', 'See and work only your own bookings (the staff member your login is linked to)',
        false, 'bookings', NULL, 'OWN', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name IN ('BOOKINGS_BOOK', 'BOOKINGS_SETUP')
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

-- Which login is this staff member? One login per person per company. Used by BOOKINGS_OWN.
ALTER TABLE booking_staff ADD COLUMN IF NOT EXISTS user_id UUID;
CREATE UNIQUE INDEX IF NOT EXISTS uq_booking_staff_user ON booking_staff (tenant_id, user_id) WHERE user_id IS NOT NULL;

-- Starting roles (ordinary roles once created; a company can rename, edit or delete them).
INSERT INTO role_templates (template_key, role_name, description, module_key, sort_order) VALUES
    ('bookings.receptionist', 'BOOKINGS RECEPTIONIST', 'Bookings starting role: look at the diary and take bookings',                              'bookings', 1),
    ('bookings.manager',      'BOOKINGS MANAGER',      'Bookings starting role: take bookings and set the business up (services, staff, hours)',   'bookings', 2),
    ('bookings.practitioner', 'BOOKINGS PRACTITIONER', 'Bookings starting role: see and work only my own bookings (link the login to a staff member)', 'bookings', 3)
ON CONFLICT (template_key) DO NOTHING;

INSERT INTO role_template_permissions (template_key, permission_name) VALUES
    ('bookings.receptionist', 'BOOKINGS_READ'),
    ('bookings.receptionist', 'BOOKINGS_BOOK'),
    ('bookings.manager',      'BOOKINGS_READ'),
    ('bookings.manager',      'BOOKINGS_BOOK'),
    ('bookings.manager',      'BOOKINGS_SETUP'),
    ('bookings.practitioner', 'BOOKINGS_OWN')
ON CONFLICT DO NOTHING;

-- Existing companies that have the module get the three roles, unless they already have a role of that name (left exactly as it is).
DO $$
DECLARE
    t      RECORD;
    rt     RECORD;
    new_id UUID;
BEGIN
    FOR t IN SELECT DISTINCT tm.tenant_id AS id FROM tenant_modules tm
             WHERE LOWER(tm.module_key) = 'bookings' AND tm.status IN ('ACTIVE', 'TRIAL') LOOP
        FOR rt IN SELECT * FROM role_templates WHERE template_key LIKE 'bookings.%' ORDER BY sort_order LOOP
            IF EXISTS (SELECT 1 FROM tenant_role_template_seeds s WHERE s.tenant_id = t.id AND s.template_key = rt.template_key) THEN
                CONTINUE;
            ELSIF EXISTS (SELECT 1 FROM roles r WHERE r.tenant_id = t.id AND r.name = rt.role_name) THEN
                INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome)
                VALUES (t.id, rt.template_key, NULL, 'NAME_TAKEN') ON CONFLICT DO NOTHING;
            ELSE
                new_id := gen_random_uuid();
                INSERT INTO roles (id, tenant_id, name, description) VALUES (new_id, t.id, rt.role_name, rt.description);
                INSERT INTO role_permissions (role_id, permission_id)
                SELECT new_id, p.id FROM role_template_permissions rtp JOIN permissions p ON p.name = rtp.permission_name
                WHERE rtp.template_key = rt.template_key;
                INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome)
                VALUES (t.id, rt.template_key, new_id, 'CREATED') ON CONFLICT DO NOTHING;
            END IF;
        END LOOP;
    END LOOP;
END $$;
