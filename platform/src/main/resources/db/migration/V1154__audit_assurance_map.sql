-- V1154: combined assurance map: who gives assurance over each audit area (gap G19).
-- Records what people tell us; the software does not judge the quality of any provider. Re-runnable.
CREATE TABLE IF NOT EXISTS audit_assurance_providers (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID         NOT NULL,
    universe_entry_id UUID         NOT NULL REFERENCES audit_universe_entries (id),
    line              VARCHAR(10)  NOT NULL CHECK (line IN ('FIRST', 'SECOND', 'THIRD', 'EXTERNAL')),
    provider          VARCHAR(200) NOT NULL,
    activity          VARCHAR(300) NOT NULL,
    last_done         DATE,
    every_months      INTEGER      CHECK (every_months IS NULL OR every_months BETWEEN 1 AND 60),
    note              VARCHAR(300),
    created_by        UUID,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_audit_assurance_area ON audit_assurance_providers (tenant_id, universe_entry_id);
