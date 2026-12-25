-- V1500: CLINIC_REPORT_READ. The right to open the practice reports (patch 1003): takings, claim outcomes, practice activity and
-- debtors by scheme. The reports hold totals only and never name a patient.
--
-- Nothing changes on the day this runs for anyone who does not use the reports. The right goes to every role that already holds
-- CLINIC_PAYMENT_REVERSE (the Clinic Administrator tier). Practice managers and others get it when the practice adds it to their
-- role. Roles that receive it have their tenant's token version raised so people sign in again once.
-- Running the script a second time grants nothing and bumps nothing.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'CLINIC_REPORT_READ', 'View the practice reports (takings, claim outcomes, activity, debtors by scheme)', true, 'clinic', 'report', 'READ', 'FINANCIAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

WITH wanted AS (
    SELECT DISTINCT rp.role_id, np.id AS permission_id
    FROM permissions old
    JOIN role_permissions rp ON rp.permission_id = old.id
    JOIN permissions np ON np.name = 'CLINIC_REPORT_READ'
    WHERE old.name = 'CLINIC_PAYMENT_REVERSE'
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
