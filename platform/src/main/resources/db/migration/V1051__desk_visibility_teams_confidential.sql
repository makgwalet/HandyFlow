-- Desk: restricted ticket visibility, teams, and confidential tickets.
--
-- Until now anyone with DESK_READ saw every ticket in the company. From now on:
--   DESK_VIEW_ALL      sees every ordinary ticket (not confidential ones). Given below to every role that already holds
--                      DESK_MANAGE or DESK_ADMIN, so managers and administrators lose nothing.
--   DESK_CONFIDENTIAL  may see every confidential ticket (HR, payroll, legal, other). Given to nobody automatically.
-- Everyone else sees tickets they created, are assigned, must approve, or that belong to a team they are in.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'DESK_VIEW_ALL', 'See every ordinary Desk ticket in the company, not only your own, assigned or team tickets',
        true, 'desk', NULL, 'VIEW_ALL', 'SENSITIVE', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES (gen_random_uuid(), 'DESK_CONFIDENTIAL', 'See every confidential Desk ticket (HR, payroll, legal and other restricted records)',
        true, 'desk', NULL, 'CONFIDENTIAL', 'SENSITIVE', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, v.id
FROM role_permissions rp
JOIN permissions p ON p.id = rp.permission_id AND p.name IN ('DESK_MANAGE', 'DESK_ADMIN')
CROSS JOIN (SELECT id FROM permissions WHERE name = 'DESK_VIEW_ALL') v
WHERE NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = v.id);

-- Starting-role definitions for companies registered from now on follow the same rule.
INSERT INTO role_template_permissions (template_key, permission_name)
SELECT DISTINCT template_key, 'DESK_VIEW_ALL' FROM role_template_permissions
WHERE permission_name IN ('DESK_MANAGE', 'DESK_ADMIN')
ON CONFLICT DO NOTHING;

-- Teams (queues): a ticket assigned to a team is visible to the team's members.
CREATE TABLE desk_teams (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID         NOT NULL,
    name       VARCHAR(100) NOT NULL,
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_desk_team_name UNIQUE (tenant_id, name)
);

CREATE TABLE desk_team_members (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    team_id   UUID NOT NULL REFERENCES desk_teams(id) ON DELETE CASCADE,
    user_id   UUID NOT NULL,
    CONSTRAINT uq_desk_team_member UNIQUE (team_id, user_id)
);
CREATE INDEX idx_desk_team_members_user ON desk_team_members (tenant_id, user_id);

-- Confidential tickets and their access list.
ALTER TABLE desk_tickets
    ADD COLUMN team_id              UUID,
    ADD COLUMN restricted           BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN restriction_category VARCHAR(10) CHECK (restriction_category IN ('HR','PAYROLL','LEGAL','OTHER')),
    ADD CONSTRAINT ck_desk_restricted_category CHECK (restricted = FALSE OR restriction_category IS NOT NULL);
CREATE INDEX idx_desk_tickets_team ON desk_tickets (tenant_id, team_id) WHERE team_id IS NOT NULL;

CREATE TABLE desk_ticket_access (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    ticket_id UUID NOT NULL REFERENCES desk_tickets(id) ON DELETE CASCADE,
    user_id   UUID NOT NULL,
    added_by  UUID,
    added_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_desk_ticket_access UNIQUE (ticket_id, user_id)
);

-- Every look at a confidential ticket is kept: who, when, and what they did.
CREATE TABLE desk_confidential_access_log (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID        NOT NULL,
    ticket_id UUID        NOT NULL,
    user_id   UUID,
    action    VARCHAR(30) NOT NULL,
    at        TIMESTAMP   NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_desk_conf_log_ticket ON desk_confidential_access_log (tenant_id, ticket_id, at);
