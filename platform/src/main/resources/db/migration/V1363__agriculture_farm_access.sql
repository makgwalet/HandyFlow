-- V1363: per-user farm access for Agriculture (Part B of docs/agriculture/AGRICULTURE-PERMISSION-AND-FARM-SCOPE-PROPOSAL-2026-12-17.md).
-- Design: docs/agriculture/AGRICULTURE-FARM-ACCESS-AUDIT-2026-12-17.md.
--
-- Nothing changes when this runs: no row means the user may use every farm of the tenant, exactly as before. A user is restricted only
-- when an owner sets it. The flag and the farm list are separate so that "restricted to no farms" is possible and an empty list never
-- silently means "all". This patch only stores the data; enforcement comes in a later patch.
-- user_id has no foreign key because the users table belongs to another module; rows for a deleted user are harmless and ignored.

CREATE TABLE IF NOT EXISTS ag_farm_scope (
    id          UUID PRIMARY KEY,
    tenant_id   UUID        NOT NULL,
    user_id     UUID        NOT NULL,
    restricted  BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_by  UUID,
    updated_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_ag_farm_scope_user UNIQUE (tenant_id, user_id)
);

CREATE TABLE IF NOT EXISTS ag_farm_access (
    id          UUID PRIMARY KEY,
    tenant_id   UUID        NOT NULL,
    user_id     UUID        NOT NULL,
    farm_id     UUID        NOT NULL REFERENCES ag_farms (id) ON DELETE CASCADE,
    granted_by  UUID,
    granted_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_ag_farm_access UNIQUE (tenant_id, user_id, farm_id)
);
CREATE INDEX IF NOT EXISTS idx_ag_farm_access_user ON ag_farm_access (tenant_id, user_id);
CREATE INDEX IF NOT EXISTS idx_ag_farm_access_farm ON ag_farm_access (tenant_id, farm_id);
