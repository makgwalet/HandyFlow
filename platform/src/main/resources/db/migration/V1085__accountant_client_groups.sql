-- V1085: client groups. A family, a holding structure or a set of related entities (a person, their company and their
-- trust) can be kept together so the practice sees them as one relationship.
-- A client belongs to at most one group. Reuses ACCOUNTANT_CLIENT_WRITE (V1082) and ACCOUNTANT_CLIENT_READ (V1083), so
-- there are no new permissions and nobody's access changes. Re-runnable.

CREATE TABLE IF NOT EXISTS acc_client_groups (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    name        VARCHAR(120) NOT NULL,
    notes       VARCHAR(500),
    created_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_acc_client_groups_name ON acc_client_groups (tenant_id, lower(name));

ALTER TABLE acc_clients ADD COLUMN IF NOT EXISTS group_id UUID REFERENCES acc_client_groups (id);
CREATE INDEX IF NOT EXISTS idx_acc_clients_group ON acc_clients (tenant_id, group_id) WHERE group_id IS NOT NULL;
