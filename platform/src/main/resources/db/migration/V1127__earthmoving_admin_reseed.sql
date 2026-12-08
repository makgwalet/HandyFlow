-- Earthmoving audit 4.1: V424 gave EARTHMOVING_ADMIN to every role that holds USER_DELETE. ADMIN now also covers raising,
-- voiding and reopening hire charges, billing runs, rates, profitability, telematics mapping and alert routing, so it must
-- not follow a user-management permission.
-- From now on only the roles named ADMIN and OWNER hold it, the same roles that already hold EARTHMOVING_RELEASE.
-- Anything taken away is copied to earthmoving_permission_revoked first, so an administrator can give it back to a role on purpose:
--   INSERT INTO role_permissions (role_id, permission_id) SELECT role_id, permission_id FROM earthmoving_permission_revoked WHERE role_id = '<role id>';
CREATE TABLE IF NOT EXISTS earthmoving_permission_revoked (
    role_id       UUID NOT NULL,
    permission_id UUID NOT NULL,
    role_name     VARCHAR(100),
    tenant_id     UUID,
    revoked_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (role_id, permission_id)
);

INSERT INTO earthmoving_permission_revoked (role_id, permission_id, role_name, tenant_id)
SELECT rp.role_id, rp.permission_id, r.name, r.tenant_id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'EARTHMOVING_ADMIN'
  JOIN roles r ON r.id = rp.role_id
 WHERE r.name NOT IN ('ADMIN', 'OWNER')
ON CONFLICT DO NOTHING;

DELETE FROM role_permissions rp
 USING permissions p, roles r
 WHERE rp.permission_id = p.id AND p.name = 'EARTHMOVING_ADMIN'
   AND rp.role_id = r.id AND r.name NOT IN ('ADMIN', 'OWNER');

-- The people who own the practice keep it even if their role was created without the permission.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'EARTHMOVING_ADMIN'
 WHERE r.name IN ('ADMIN', 'OWNER')
ON CONFLICT DO NOTHING;

UPDATE permissions SET description =
    'Retire, delete and dispose of machines; raise, void and reopen hire charges; run billing; set rates; see profitability; configure alerts and telematics. Does not include release.'
 WHERE name = 'EARTHMOVING_ADMIN';
