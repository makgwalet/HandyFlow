-- V1262: per-company project rules (audit P1-2 / D3). Until now the approval gate, the three self-approval switches and the working days
-- were server settings (YAML) shared by every company. A column left empty means "use the server default", so nothing changes on deploy.
ALTER TABLE project_settings ALTER COLUMN restrict_to_members DROP NOT NULL;
ALTER TABLE project_settings ADD COLUMN IF NOT EXISTS require_approval_gate          BOOLEAN;
ALTER TABLE project_settings ADD COLUMN IF NOT EXISTS allow_self_approval_projects   BOOLEAN;
ALTER TABLE project_settings ADD COLUMN IF NOT EXISTS allow_self_approval_changes    BOOLEAN;
ALTER TABLE project_settings ADD COLUMN IF NOT EXISTS allow_self_approval_documents  BOOLEAN;
ALTER TABLE project_settings ADD COLUMN IF NOT EXISTS working_days                   VARCHAR(40);
