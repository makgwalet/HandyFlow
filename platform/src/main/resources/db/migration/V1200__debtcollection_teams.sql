-- Debt Collection: team scope. Off until a role loses DEBTCOLLECTION_ALL_TEAMS.
--   DEBTCOLLECTION_ALL_TEAMS  see every case. Granted to every role holding any Debt Collection permission, so nobody
--                             loses access on day one. Take it off a role and its people see only cases that have no
--                             team, cases of a team they belong to, and cases assigned to them.
-- Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'DEBTCOLLECTION_ALL_TEAMS', 'See every collection case, not only those of your teams')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions
   SET module_key = 'debtcollection', resource = 'all', verb = 'TEAMS', sensitivity = 'NORMAL',
       requires_second_person = false, grantable_by = 'ADMIN'
 WHERE name = 'DEBTCOLLECTION_ALL_TEAMS';

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name IN ('DEBTCOLLECTION_READ', 'DEBTCOLLECTION_MANAGE', 'DEBTCOLLECTION_ADMIN')
  JOIN permissions np ON np.name = 'DEBTCOLLECTION_ALL_TEAMS'
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS debtcollection_teams (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    name       VARCHAR(100) NOT NULL,
    active     BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_debtcollection_team_name ON debtcollection_teams (tenant_id, lower(name));

CREATE TABLE IF NOT EXISTS debtcollection_team_members (
    team_id   UUID NOT NULL REFERENCES debtcollection_teams(id) ON DELETE CASCADE,
    tenant_id UUID NOT NULL,
    user_id   UUID NOT NULL,
    added_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (team_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_debtcollection_team_members_user ON debtcollection_team_members (tenant_id, user_id);

ALTER TABLE debtcollection_cases ADD COLUMN IF NOT EXISTS team_id UUID;
CREATE INDEX IF NOT EXISTS idx_debtcollection_cases_team ON debtcollection_cases (tenant_id, team_id);
