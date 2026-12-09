-- External auditor audit finding F3: the business side of the external audit was authorised by Internal Audit's permissions
-- (AUDIT_MANAGE / AUDIT_ADMIN), and every engagement action by the one invite permission. Internal Audit is retiring AUDIT_MANAGE and
-- AUDIT_ADMIN from roles (docs/internalaudit/retire-legacy-permissions.sql), which would have taken external-audit access away
-- without notice. These permissions belong to the external audit.
--   EXTERNAL_AUDIT_READ               see the external audit screens: requests, queries, shares, engagements, dashboard
--   EXTERNAL_AUDIT_MANAGE             answer evidence requests and queries, raise requests
--   EXTERNAL_AUDIT_SHARE              share or withdraw evidence and control exceptions
--   EXTERNAL_AUDIT_ENGAGEMENT_MANAGE  create, change, start, complete and archive engagements
-- Whoever could do these things keeps doing them: the grants below copy today's access. The endpoints accept the new permission OR
-- the old one, so nothing stops working. Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'EXTERNAL_AUDIT_READ',              'See the external audit screens'),
    (gen_random_uuid(), 'EXTERNAL_AUDIT_MANAGE',            'Answer external auditors'' evidence requests and queries'),
    (gen_random_uuid(), 'EXTERNAL_AUDIT_SHARE',             'Share evidence and control exceptions with external auditors'),
    (gen_random_uuid(), 'EXTERNAL_AUDIT_ENGAGEMENT_MANAGE', 'Create, start, complete and archive external audit engagements')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = 'auditor', resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = false, grantable_by = 'ADMIN'
  FROM (VALUES
    ('EXTERNAL_AUDIT_READ',              'audit', 'READ',   'NORMAL'),
    ('EXTERNAL_AUDIT_MANAGE',            'audit', 'MANAGE', 'SENSITIVE'),
    ('EXTERNAL_AUDIT_SHARE',             'audit', 'SHARE',  'SENSITIVE'),
    ('EXTERNAL_AUDIT_ENGAGEMENT_MANAGE', 'audit', 'ENGAGEMENT_MANAGE', 'SENSITIVE')
  ) AS v(name, resource, verb, sensitivity)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id
  JOIN permissions np ON np.name = CASE
         WHEN op.name IN ('AUDIT_MANAGE', 'AUDIT_ADMIN') THEN 'EXTERNAL_AUDIT_MANAGE'
         WHEN op.name = 'EXTERNAL_AUDIT_INVITE'          THEN 'EXTERNAL_AUDIT_ENGAGEMENT_MANAGE'
       END
 WHERE op.name IN ('AUDIT_MANAGE', 'AUDIT_ADMIN', 'EXTERNAL_AUDIT_INVITE')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('AUDIT_MANAGE', 'AUDIT_ADMIN', 'EXTERNAL_AUDIT_INVITE')
  JOIN permissions np ON np.name = 'EXTERNAL_AUDIT_READ'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('AUDIT_ADMIN', 'AUDIT_EXTERNAL_SHARE')
  JOIN permissions np ON np.name = 'EXTERNAL_AUDIT_SHARE'
ON CONFLICT DO NOTHING;
