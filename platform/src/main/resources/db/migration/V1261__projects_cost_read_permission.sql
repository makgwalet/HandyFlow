-- V1261: PM_COST_READ (audit P0-1 / P1-12). Seeing money on a project (budgets, costs, rates, margins) becomes its own permission instead of
-- coming with PM_READ. Every role that can read projects today keeps cost today (granted below), so nothing disappears on the day this
-- is deployed; a company then takes it away from the roles that should not see money (for example site staff and viewers).
-- On a company with "projects limited to their members" switched on, the member's project role must also allow cost.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'PM_COST_READ', 'See budgets, costs, rates and margins on projects')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions
   SET module_key = 'projects', resource = 'cost', verb = 'READ', sensitivity = 'FINANCIAL',
       requires_second_person = false, grantable_by = 'ADMIN'
 WHERE name = 'PM_COST_READ';

INSERT INTO role_permissions (role_id, permission_id)
SELECT rp.role_id, c.id
  FROM role_permissions rp
  JOIN permissions r ON r.id = rp.permission_id AND r.name = 'PM_READ'
  CROSS JOIN permissions c
 WHERE c.name = 'PM_COST_READ'
ON CONFLICT DO NOTHING;
