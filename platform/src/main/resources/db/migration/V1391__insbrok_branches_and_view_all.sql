-- Insurance Brokerage: branches and a "see all clients" permission.
-- Nothing changes on the day this runs: the branch switch is off, no branches exist, and no role is given the new permission.
-- Branch names are the company's own (kept with the other labels, kind BRANCH). A client has at most one branch and a person has at most one.
-- With the switch on, people who are not admins and do not hold INSURANCEBROKERAGE_VIEW_ALL see only the clients in their own branch.
ALTER TABLE insbrok_settings ADD COLUMN IF NOT EXISTS branch_scope_on BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE insbrok_clients ADD COLUMN IF NOT EXISTS branch_label_id UUID;
CREATE INDEX IF NOT EXISTS idx_insbrok_clients_branch ON insbrok_clients (tenant_id, branch_label_id);

CREATE TABLE IF NOT EXISTS insbrok_user_branches (
    tenant_id       UUID NOT NULL,
    user_id         UUID NOT NULL,
    branch_label_id UUID NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, user_id)
);

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
VALUES
    (gen_random_uuid(), 'INSURANCEBROKERAGE_VIEW_ALL', 'See every client while adviser or branch access is switched on', true, 'insurancebrokerage', NULL, 'VIEW_ALL', 'NORMAL', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;
