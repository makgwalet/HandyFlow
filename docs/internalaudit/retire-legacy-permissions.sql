-- Retires AUDIT_MANAGE and AUDIT_ADMIN from roles. NOT a Flyway migration: run it by hand, once the checks pass.
-- NOTE: the external-audit endpoints no longer depend on AUDIT_MANAGE/AUDIT_ADMIN alone: V1202 gives their holders EXTERNAL_AUDIT_READ / _MANAGE / _SHARE / _ENGAGEMENT_MANAGE. Run V1202 (it is a normal migration) before this script.
--
--   psql -v ON_ERROR_STOP=1 -f retire-legacy-permissions.sql                                        -- dry run: shows what would change, then rolls back
--   psql -v ON_ERROR_STOP=1 -v apply=on -v endpoints_ready=on -f retire-legacy-permissions.sql      -- does it
--
-- Two switches, both off by default:
--   apply=on            commit instead of rolling back.
--   endpoints_ready=on  you confirm that no endpoint still needs AUDIT_MANAGE or AUDIT_ADMIN on its own. Since V1133 (patch 0399) none do on the server, and AuditLegacyRetirementTest pins that at 0; this switch is
--                       your confirmation that you have read check-legacy-readiness.sql and the screens/roles you rely on. With apply=on and without endpoints_ready=on the script refuses and rolls back.
--
-- Before running it for real:
--   1. mvn test passes. AuditLegacyRetirementTest reports how many endpoints still depend on an old permission alone; that number must be 0.
--   2. check-legacy-readiness.sql has been read, and the people who hold the roles listed as "skipped" are known.
--
-- What it does: removes AUDIT_MANAGE from a role only if the role holds all 15 permissions it was split into, and removes AUDIT_ADMIN only if the
-- role holds all 7 it was split into. A role missing any of them is skipped and reported, so nobody loses access. It does not delete the
-- permission rows themselves, so code that still names them keeps working and the change can be undone by re-granting. It does not touch
-- AUDIT_READ, AUDIT_INVESTIGATE or AUDIT_COMMITTEE_READ.
--
-- To undo: INSERT INTO role_permissions (role_id, permission_id) for the roles listed in the "removed" output that was printed when you ran it.
-- Keep that output.

\if :{?apply}
\else
  \set apply off
\endif
\if :{?endpoints_ready}
\else
  \set endpoints_ready off
\endif

BEGIN;

CREATE TEMP TABLE legacy_removed (role_name text, role_id uuid, permission text, permission_id uuid) ON COMMIT DROP;
CREATE TEMP TABLE legacy_skipped (role_name text, permission text, missing integer) ON COMMIT DROP;

WITH manage_split AS (
    SELECT unnest(ARRAY['AUDIT_WORKPAPER_REVIEW', 'AUDIT_RISK_OVERRIDE', 'AUDIT_UNIVERSE_MANAGE', 'AUDIT_RISK_REGISTER_MANAGE', 'AUDIT_PLAN_MANAGE',
                        'AUDIT_ENGAGEMENT_MANAGE', 'AUDIT_TESTING_MANAGE', 'AUDIT_WORKPAPER_MANAGE', 'AUDIT_FINDING_MANAGE',
                        'AUDIT_REPORT_MANAGE', 'AUDIT_PROGRAMME_MANAGE', 'AUDIT_QUALITY_MANAGE', 'AUDIT_FOLLOWUP_MANAGE', 'AUDIT_MONITORING_MANAGE', 'AUDIT_ACTION_MANAGE']) AS name
), admin_split AS (
    SELECT unnest(ARRAY['AUDIT_PLAN_APPROVE', 'AUDIT_EVIDENCE_READ_LOG', 'AUDIT_FINDING_CLOSE', 'AUDIT_EXTERNAL_SHARE', 'AUDIT_SETTINGS_MANAGE', 'AUDIT_REPORT_ISSUE', 'AUDIT_HEAD_APPROVE']) AS name
), held AS (
    SELECT r.id AS role_id, r.name AS role_name, old.id AS old_id, old.name AS old_name,
           (SELECT COUNT(*) FROM (SELECT name FROM manage_split WHERE old.name = 'AUDIT_MANAGE'
                                  UNION ALL SELECT name FROM admin_split WHERE old.name = 'AUDIT_ADMIN') need
             WHERE NOT EXISTS (SELECT 1 FROM role_permissions x JOIN permissions xp ON xp.id = x.permission_id
                                WHERE x.role_id = r.id AND xp.name = need.name)) AS missing
      FROM roles r
      JOIN role_permissions rp ON rp.role_id = r.id
      JOIN permissions old ON old.id = rp.permission_id AND old.name IN ('AUDIT_MANAGE', 'AUDIT_ADMIN')
)
INSERT INTO legacy_skipped SELECT role_name, old_name, missing::integer FROM held WHERE missing > 0;

INSERT INTO legacy_removed (role_name, role_id, permission, permission_id)
SELECT r.name, r.id, old.name, old.id
  FROM roles r
  JOIN role_permissions rp ON rp.role_id = r.id
  JOIN permissions old ON old.id = rp.permission_id AND old.name IN ('AUDIT_MANAGE', 'AUDIT_ADMIN')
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
  \if :endpoints_ready
    \echo
    \echo 'COMMITTING'
    COMMIT;
  \else
    \echo
    \echo 'REFUSED: apply=on needs endpoints_ready=on, and some endpoints still need AUDIT_MANAGE or AUDIT_ADMIN on their own. Rolled back. Nothing changed.'
    ROLLBACK;
  \endif
\else
  \echo
  \echo 'DRY RUN: rolled back. Nothing changed. Run again with -v apply=on -v endpoints_ready=on to apply.'
  ROLLBACK;
\endif
