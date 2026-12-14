-- Booking agency: narrower permissions, starting roles, and the records POPIA asks of an operator.
--
-- BOOKINGAGENCY_MANAGE did everything that was not administration: diary work AND money. Three narrower permissions split it:
--   BOOKINGAGENCY_BOOK     taking bookings: create, move, cancel, complete, no-show.
--   BOOKINGAGENCY_SETUP    setting a client up: client details, staff, services, hours, days off.
--   BOOKINGAGENCY_BILLING  money: invoices, payments, voids, statements and their PDFs.
-- BOOKINGAGENCY_MANAGE still opens everything it did, so no existing role loses access and none is given the new permissions.
-- The ADMIN role of each company gets all three. Starting roles are offered to companies that have the module.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'BOOKINGAGENCY_BOOK', 'Take bookings for clients: create, move, cancel, complete, no-show',
        false, 'bookingagency', NULL, 'BOOK', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'BOOKINGAGENCY_SETUP', 'Set clients up: client details, staff, services, working hours, days off',
        false, 'bookingagency', NULL, 'SETUP', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'BOOKINGAGENCY_BILLING', 'Booking agency money: invoices, payments, voids, statements',
        false, 'bookingagency', NULL, 'BILLING', 'FINANCIAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name IN ('BOOKINGAGENCY_BOOK', 'BOOKINGAGENCY_SETUP', 'BOOKINGAGENCY_BILLING')
  AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

-- Starting roles (ordinary roles once created; a company can rename, edit or delete them).
INSERT INTO role_templates (template_key, role_name, description, module_key, sort_order) VALUES
    ('bookingagency.agent',     'BOOKING AGENT',     'Booking Agency starting role: look at diaries and take bookings for clients',                       'bookingagency', 1),
    ('bookingagency.team-lead', 'BOOKING TEAM LEAD', 'Booking Agency starting role: take bookings and set clients up (staff, services, hours, days off)', 'bookingagency', 2),
    ('bookingagency.billing',   'BOOKING BILLING',   'Booking Agency starting role: invoices, payments and statements',                                   'bookingagency', 3)
ON CONFLICT (template_key) DO NOTHING;

INSERT INTO role_template_permissions (template_key, permission_name) VALUES
    ('bookingagency.agent',     'BOOKINGAGENCY_READ'),
    ('bookingagency.agent',     'BOOKINGAGENCY_BOOK'),
    ('bookingagency.team-lead', 'BOOKINGAGENCY_READ'),
    ('bookingagency.team-lead', 'BOOKINGAGENCY_BOOK'),
    ('bookingagency.team-lead', 'BOOKINGAGENCY_SETUP'),
    ('bookingagency.billing',   'BOOKINGAGENCY_READ'),
    ('bookingagency.billing',   'BOOKINGAGENCY_BILLING')
ON CONFLICT DO NOTHING;

-- Existing companies that have the module get the three roles, unless they already have a role of that name (left exactly as it is).
DO $$
DECLARE
    t      RECORD;
    rt     RECORD;
    new_id UUID;
BEGIN
    FOR t IN SELECT DISTINCT tm.tenant_id AS id FROM tenant_modules tm
             WHERE LOWER(tm.module_key) = 'bookingagency' AND tm.status IN ('ACTIVE', 'TRIAL') LOOP
        FOR rt IN SELECT * FROM role_templates WHERE template_key LIKE 'bookingagency.%' ORDER BY sort_order LOOP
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

-- POPIA: the agency is an operator for each client's customers' personal information.
-- Who looked at, or changed, a client's customer details. Never edited or deleted by the application.
CREATE TABLE IF NOT EXISTS booka_access_log (
    id         UUID         NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    tenant_id  UUID         NOT NULL,
    client_id  UUID         NOT NULL,
    booking_id UUID,
    user_id    UUID,
    user_name  VARCHAR(200),
    action     VARCHAR(30)  NOT NULL,
    detail     VARCHAR(300),
    at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_booka_access_client_at ON booka_access_log (client_id, at DESC);
CREATE INDEX IF NOT EXISTS idx_booka_access_dedupe ON booka_access_log (client_id, user_id, action, at DESC);

-- One row per client: the signed operator agreement, and when its customer data was last exported or removed.
CREATE TABLE IF NOT EXISTS booka_client_privacy (
    client_id                 UUID         NOT NULL PRIMARY KEY,
    tenant_id                 UUID         NOT NULL,
    operator_agreement_on     DATE,
    operator_agreement_ref    VARCHAR(200),
    last_export_at            TIMESTAMPTZ,
    customer_data_removed_at  TIMESTAMPTZ,
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_booka_privacy_tenant ON booka_client_privacy (tenant_id);
