-- V1424__insurance_asset_link.sql
-- INS-3: link a policy item to a real asset (vehicle, machine, building) and keep a "not needed" list for the cover-gap report.

ALTER TABLE ins_policy_items ADD COLUMN IF NOT EXISTS asset_source VARCHAR(30);
ALTER TABLE ins_policy_items ADD COLUMN IF NOT EXISTS asset_id UUID;
ALTER TABLE ins_policy_items ADD COLUMN IF NOT EXISTS asset_name VARCHAR(300);  -- name at the time of linking, so history still reads right if the asset is renamed or removed

ALTER TABLE ins_policy_items DROP CONSTRAINT IF EXISTS ck_ins_items_link;
ALTER TABLE ins_policy_items ADD CONSTRAINT ck_ins_items_link CHECK ((asset_source IS NULL) = (asset_id IS NULL));

CREATE INDEX IF NOT EXISTS idx_ins_items_asset ON ins_policy_items (tenant_id, asset_source, asset_id) WHERE asset_id IS NOT NULL;
-- the same asset may not be listed twice on one policy
CREATE UNIQUE INDEX IF NOT EXISTS uq_ins_items_policy_asset ON ins_policy_items (policy_id, asset_source, asset_id) WHERE asset_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS ins_asset_exclusions (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    asset_source  VARCHAR(30) NOT NULL,
    asset_id      UUID NOT NULL,
    reason        VARCHAR(300) NOT NULL,
    excluded_by   UUID,
    excluded_name VARCHAR(200),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ins_asset_exclusion UNIQUE (tenant_id, asset_source, asset_id)
);
