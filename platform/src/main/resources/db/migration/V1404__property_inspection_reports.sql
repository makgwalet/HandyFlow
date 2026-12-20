-- V1404: inspection reports with items, photos and signing (PR-13), and photos on maintenance requests.
-- Reports made with the new screens start as DRAFT and are locked when SIGNED. Reports logged the old way stay as they were (LEGACY).

ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS status              VARCHAR(10) NOT NULL DEFAULT 'LEGACY';
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS number              VARCHAR(30);
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS tenant_present      BOOLEAN;
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS tenant_rep          VARCHAR(100);
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS agent_name          VARCHAR(100);
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS electricity_reading VARCHAR(30);
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS water_reading       VARCHAR(30);
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS keys_handed         INTEGER;
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS signed_at           TIMESTAMP;
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS signed_by           UUID;
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS tenant_signed_name  VARCHAR(100);
ALTER TABLE property_inspections ADD COLUMN IF NOT EXISTS agent_signed_name   VARCHAR(100);

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_inspection_status') THEN
        ALTER TABLE property_inspections ADD CONSTRAINT chk_inspection_status CHECK (status IN ('LEGACY','DRAFT','SIGNED'));
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_inspection_number ON property_inspections (tenant_id, number) WHERE number IS NOT NULL;

-- One line per item per room.
CREATE TABLE IF NOT EXISTS property_inspection_items (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL,
    inspection_id UUID          NOT NULL REFERENCES property_inspections(id) ON DELETE CASCADE,
    sort_order    INTEGER       NOT NULL,
    room          VARCHAR(60)   NOT NULL,
    item          VARCHAR(80)   NOT NULL,
    condition     VARCHAR(10)   NOT NULL,                       -- GOOD, FAIR, POOR, DAMAGED, NA
    notes         VARCHAR(500),
    est_cost      NUMERIC(12,2),
    CONSTRAINT chk_inspection_item_condition CHECK (condition IN ('GOOD','FAIR','POOR','DAMAGED','NA')),
    CONSTRAINT chk_inspection_item_cost CHECK (est_cost IS NULL OR est_cost >= 0)
);
CREATE INDEX IF NOT EXISTS ix_inspection_items ON property_inspection_items (inspection_id, sort_order);

-- Photos for an inspection or a maintenance request. The picture itself is in file storage; this row holds the key.
CREATE TABLE IF NOT EXISTS property_media (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID          NOT NULL,
    subject_type  VARCHAR(12)   NOT NULL,                       -- INSPECTION, MAINTENANCE
    subject_id    UUID          NOT NULL,
    item_id       UUID,
    room          VARCHAR(60),
    caption       VARCHAR(200),
    ref_no        INTEGER       NOT NULL,                       -- the P1, P2 on the printed report
    storage_key   VARCHAR(500)  NOT NULL,
    content_type  VARCHAR(40)   NOT NULL,
    size_bytes    INTEGER       NOT NULL,
    uploaded_by   UUID,
    uploaded_by_portal BOOLEAN  NOT NULL DEFAULT FALSE,
    uploaded_at   TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_property_media_subject CHECK (subject_type IN ('INSPECTION','MAINTENANCE'))
);
CREATE INDEX IF NOT EXISTS ix_property_media_subject ON property_media (tenant_id, subject_type, subject_id, ref_no);
CREATE UNIQUE INDEX IF NOT EXISTS uq_property_media_ref ON property_media (subject_type, subject_id, ref_no);
