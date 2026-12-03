-- Retires ACCOUNTANT_WRITE and ACCOUNTANT_READ from roles. NOT a Flyway migration: run it by hand, once the checks pass.
--
--   psql -v ON_ERROR_STOP=1 -f retire-legacy-permissions.sql                  -- dry run: shows what would change, then rolls back
--   psql -v ON_ERROR_STOP=1 -v apply=on -f retire-legacy-permissions.sql      -- does it
--
-- Before running it for real:
--   1. mvn test passes (the source scans prove every endpoint and screen also accepts a split permission).
--   2. check-permission-split.sql and check-role-templates.sql return what they should.
--   3. check-legacy-readiness.sql has been read, and the people who hold the roles listed as "skipped" are known.
--
-- What it does: removes ACCOUNTANT_WRITE from a role only if the role holds all 14 permissions it was split into, and
-- removes ACCOUNTANT_READ only if the role holds all 5 read permissions. A role missing any of them is skipped and
-- reported, so nobody loses access. It does not delete the permission rows themselves, so code that still names them
-- keeps working and the change can be undone by re-granting. It does not touch ACCOUNTANT_ALL_CLIENTS, SIGNOFF or ASSIGN.
--
-- To undo: INSERT INTO role_permissions (role_id, permission_id) SELECT role_id, <old permission id> ... for the roles
-- listed in the "removed" output that was printed when you ran it. Keep that output.

\if :{?apply}
\else
  \set apply off
\endif

BEGIN;

CREATE TEMP TABLE legacy_removed (role_name text, role_id uuid, permission text, permission_id uuid) ON COMMIT DROP;
CREATE TEMP TABLE legacy_skipped (role_name text, permission text, missing integer) ON COMMIT DROP;

WITH write_split AS (
    SELECT unnest(ARRAY['ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_PORTAL_MANAGE', 'ACCOUNTANT_PRACTICE_MANAGE', 'ACCOUNTANT_FICA_WRITE',
                        'ACCOUNTANT_FICA_APPROVE', 'ACCOUNTANT_TAX_WRITE', 'ACCOUNTANT_JOURNAL_WRITE', 'ACCOUNTANT_JOURNAL_POST',
                        'ACCOUNTANT_BILLING_WRITE', 'ACCOUNTANT_PAYMENT_RECORD', 'ACCOUNTANT_TIME_WRITE', 'ACCOUNTANT_ENGAGEMENT_WRITE',
                        'ACCOUNTANT_WORKPAPER_WRITE', 'ACCOUNTANT_WORKPAPER_REVIEW']) AS name
), read_split AS (
    SELECT unnest(ARRAY['ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_FICA_READ', 'ACCOUNTANT_FINANCE_READ',
                        'ACCOUNTANT_PRACTICE_READ', 'ACCOUNTANT_WORKPAPER_READ']) AS name
), held AS (
    SELECT r.id AS role_id, r.name AS role_name, old.id AS old_id, old.name AS old_name,
           (SELECT COUNT(*) FROM (SELECT name FROM write_split WHERE old.name = 'ACCOUNTANT_WRITE'
                                  UNION ALL SELECT name FROM read_split WHERE old.name = 'ACCOUNTANT_READ') need
             WHERE NOT EXISTS (SELECT 1 FROM role_permissions x JOIN permissions xp ON xp.id = x.permission_id
                                WHERE x.role_id = r.id AND xp.name = need.name)) AS missing
      FROM roles r
      JOIN role_permissions rp ON rp.role_id = r.id
      JOIN permissions old ON old.id = rp.permission_id AND old.name IN ('ACCOUNTANT_WRITE', 'ACCOUNTANT_READ')
)
INSERT INTO legacy_skipped SELECT role_name, old_name, missing::integer FROM held WHERE missing > 0;

INSERT INTO legacy_removed (role_name, role_id, permission, permission_id)
SELECT r.name, r.id, old.name, old.id
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions old ON old.id = rp.permission_id AND old.name IN ('ACCOUNTANT_WRITE', 'ACCOUNTANT_READ')
 WHERE NOT EXISTS (SELECT 1 FROM legacy_skipped s WHERE s.role_name = r.name AND s.permission = old.name);

DELETE FROM role_permissions rp
 USING legacy_removed d
 WHERE rp.role_id = d.role_id AND rp.permission_id = d.permission_id;

\echo
\echo '== Removed (keep this output; it is the undo list) =='
SELECT role_name, permission FROM legacy_removed ORDER BY role_name, permission;
\echo
\echo '== Skipped: the role is missing some of the permissions the old one was split into =='
SELECT role_name, permission, missing AS split_permissions_missing FROM legacy_skipped ORDER BY role_name, permission;

\if :apply
  \echo
  \echo 'COMMITTING'
  COMMIT;
\else
  \echo
  \echo 'DRY RUN: rolled back. Nothing changed. Run again with -v apply=on to apply.'
  ROLLBACK;
\endif
