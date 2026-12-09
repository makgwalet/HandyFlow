-- Audit Practice: judgmental samples. The auditor picks the items and records why; each item is tested and ends with no exception or an exception.
-- A completed sample cannot be changed. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_samples (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL,
    engagement_id    UUID NOT NULL REFERENCES ap_engagements (id),
    seq              INT NOT NULL,
    title            VARCHAR(300) NOT NULL,
    step_id          UUID REFERENCES ap_programme_steps (id) ON DELETE SET NULL,
    workpaper_id     UUID REFERENCES ap_workpapers (id) ON DELETE SET NULL,
    population_desc  TEXT NOT NULL,
    population_count INT CHECK (population_count IS NULL OR population_count >= 0),
    population_value NUMERIC(16, 2) CHECK (population_value IS NULL OR population_value >= 0),
    selection_basis  TEXT NOT NULL,
    status           VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'COMPLETED')),
    conclusion       TEXT,
    created_by       UUID NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_by     UUID,
    completed_at     TIMESTAMPTZ,
    CONSTRAINT ck_ap_sample_done CHECK (status = 'OPEN' OR (conclusion IS NOT NULL AND btrim(conclusion) <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_sample_seq ON ap_samples (engagement_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_sample_engagement ON ap_samples (tenant_id, engagement_id);

CREATE TABLE IF NOT EXISTS ap_sample_items (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    sample_id   UUID NOT NULL REFERENCES ap_samples (id),
    seq         INT NOT NULL,
    item_ref    VARCHAR(200) NOT NULL,
    description VARCHAR(500),
    amount      NUMERIC(16, 2),
    result      VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK (result IN ('PENDING', 'NO_EXCEPTION', 'EXCEPTION')),
    note        TEXT,
    tested_by   UUID,
    tested_at   TIMESTAMPTZ,
    CONSTRAINT ck_ap_sample_exception CHECK (result <> 'EXCEPTION' OR (note IS NOT NULL AND btrim(note) <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_sample_item_seq ON ap_sample_items (sample_id, seq);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_sample_item_ref ON ap_sample_items (sample_id, lower(item_ref));

-- Once a sample is completed, neither it nor its items can change.
CREATE OR REPLACE FUNCTION ap_sample_is_fixed() RETURNS trigger AS $$
DECLARE s VARCHAR(10);
BEGIN
    IF TG_TABLE_NAME = 'ap_samples' THEN
        IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A sample cannot be deleted'; END IF;
        IF OLD.status = 'COMPLETED' THEN RAISE EXCEPTION 'A completed sample cannot be changed'; END IF;
        RETURN NEW;
    END IF;
    SELECT status INTO s FROM ap_samples WHERE id = COALESCE(NEW.sample_id, OLD.sample_id);
    IF s = 'COMPLETED' THEN RAISE EXCEPTION 'The items of a completed sample cannot be changed'; END IF;
    RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_sample_fixed ON ap_samples;
CREATE TRIGGER trg_ap_sample_fixed BEFORE UPDATE OR DELETE ON ap_samples FOR EACH ROW EXECUTE FUNCTION ap_sample_is_fixed();
DROP TRIGGER IF EXISTS trg_ap_sample_item_fixed ON ap_sample_items;
CREATE TRIGGER trg_ap_sample_item_fixed BEFORE INSERT OR UPDATE OR DELETE ON ap_sample_items FOR EACH ROW EXECUTE FUNCTION ap_sample_is_fixed();
