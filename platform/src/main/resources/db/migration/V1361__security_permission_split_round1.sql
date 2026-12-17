-- V1361: split ten permissions out of SECURITY_MANAGE and SECURITY_ADMIN (Security permission split, round 1).
-- Same method as V845 and V846. Design and route table: docs/security/SECURITY-PERMISSION-SPLIT-PROPOSAL-2026-12-17.md.
--
-- Nothing changes in what people can do on the day this runs: every role that held the permission a route used to ask
-- for gets the new permission for that route. Owners can then take them away role by role.
--   from SECURITY_MANAGE: ATTENDANCE_OVERRIDE, ROSTER_MANAGE, INCIDENT_MANAGE, INCIDENT_CLOSE, CONTROL_ROOM,
--                         PATROL_MANAGE, SITE_MANAGE, CLIENT_PORTAL_MANAGE
--   from SECURITY_ADMIN:  BILLING_MANAGE
--   ARMOURY_ADMIN:        four routes asked for SECURITY_MANAGE and two (report lost, decommission) for SECURITY_ADMIN,
--                         so it goes to holders of EITHER. That is the one place a role can gain something on day one:
--                         a role with SECURITY_MANAGE and not SECURITY_ADMIN can now also report a firearm lost and
--                         decommission it. Owners should take SECURITY_ARMOURY_ADMIN away from such roles.
--
-- Every role that receives a new permission has its tenant's token version raised (V591), so people sign in again once
-- and do not meet a 403 from a token minted before the grant. Guard-app tokens are separate and unaffected. When the
-- script is run a second time nothing is newly granted, so nothing is bumped.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'SECURITY_ATTENDANCE_OVERRIDE',   'Open or close a guard''s session, or change hours, from the office on the caller''s say-so', false, 'security', 'attendance',    'OVERRIDE', 'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_ROSTER_MANAGE',         'Build and change shifts, rotations, coverage rules and working-time policy; approve swaps',  false, 'security', 'roster',        'MANAGE',   'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_INCIDENT_MANAGE',       'Create, assign, escalate and annotate incidents; write and sign the occurrence book',        false, 'security', 'incident',      'MANAGE',   'NORMAL',    false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_INCIDENT_CLOSE',        'Resolve and reopen incidents',                                                               false, 'security', 'incident',      'CLOSE',    'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_CONTROL_ROOM',          'Alarm intake, triage, dispatch and duress',                                                  false, 'security', 'control-room',  'OPERATE',  'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_PATROL_MANAGE',         'Patrol routes and checkpoint administration',                                                false, 'security', 'patrol',        'MANAGE',   'NORMAL',    false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_SITE_MANAGE',           'Sites, post orders, contacts, branches, regions and the company time zone',                  false, 'security', 'site',          'MANAGE',   'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_BILLING_MANAGE',        'Billing previews, invoice drafts and site rates',                                            false, 'security', 'billing',       'MANAGE',   'FINANCIAL', false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_CLIENT_PORTAL_MANAGE',  'Client portal links and the monthly pack emails',                                            false, 'security', 'client-portal', 'MANAGE',   'SENSITIVE', false, 'ADMIN'),
    (gen_random_uuid(), 'SECURITY_ARMOURY_ADMIN',         'Register firearms and licences, record services and SAPS cases, report lost, decommission',  false, 'security', 'armoury',       'ADMIN',    'SENSITIVE', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

-- (new permission, the permission whose holders get it)
WITH source(new_name, old_name) AS (
    VALUES
        ('SECURITY_ATTENDANCE_OVERRIDE',  'SECURITY_MANAGE'),
        ('SECURITY_ROSTER_MANAGE',        'SECURITY_MANAGE'),
        ('SECURITY_INCIDENT_MANAGE',      'SECURITY_MANAGE'),
        ('SECURITY_INCIDENT_CLOSE',       'SECURITY_MANAGE'),
        ('SECURITY_CONTROL_ROOM',         'SECURITY_MANAGE'),
        ('SECURITY_PATROL_MANAGE',        'SECURITY_MANAGE'),
        ('SECURITY_SITE_MANAGE',          'SECURITY_MANAGE'),
        ('SECURITY_CLIENT_PORTAL_MANAGE', 'SECURITY_MANAGE'),
        ('SECURITY_BILLING_MANAGE',       'SECURITY_ADMIN'),
        ('SECURITY_ARMOURY_ADMIN',        'SECURITY_MANAGE'),
        ('SECURITY_ARMOURY_ADMIN',        'SECURITY_ADMIN')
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
