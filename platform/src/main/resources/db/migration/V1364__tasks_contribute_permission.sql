-- V1364: TASKS_CONTRIBUTE. Lets a read-only person comment on a task, tick checklist items, complete tasks assigned to or created by
-- them, and log their own time, without being able to create, edit, move or delete tasks.
--
-- Nothing changes on the day this runs: every role that holds TASKS_MANAGE gets TASKS_CONTRIBUTE. Owners can then give it to
-- roles that hold TASKS_READ only. A role still needs TASKS_READ to open the screens.
-- Roles that receive it have their tenant's token version raised (V591) so people sign in again once.
-- Running the script a second time grants nothing and bumps nothing.

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'TASKS_CONTRIBUTE', 'Comment on tasks, tick checklist items, complete own tasks and log own time', false, 'tasks', NULL, 'CONTRIBUTE', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

WITH wanted AS (
    SELECT DISTINCT rp.role_id, np.id AS permission_id
    FROM permissions old
    JOIN role_permissions rp ON rp.permission_id = old.id
    JOIN permissions np ON np.name = 'TASKS_CONTRIBUTE'
    WHERE old.name = 'TASKS_MANAGE'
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
