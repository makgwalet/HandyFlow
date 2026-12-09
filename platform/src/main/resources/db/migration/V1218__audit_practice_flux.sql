-- Audit Practice: flux (year-on-year change) review. The firm sets its own thresholds; lines that move more than that need an explanation.
-- Explanations are kept as a history: a new one is added, the old stays. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_flux_settings (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID NOT NULL,
    engagement_id     UUID NOT NULL REFERENCES ap_engagements (id),
    percent_threshold NUMERIC(8, 2) CHECK (percent_threshold IS NULL OR percent_threshold >= 0),
    amount_threshold  NUMERIC(16, 2) CHECK (amount_threshold IS NULL OR amount_threshold >= 0),
    set_by            UUID NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_flux_settings ON ap_flux_settings (engagement_id);

CREATE TABLE IF NOT EXISTS ap_flux_explanations (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    caption       VARCHAR(200) NOT NULL,
    explanation   TEXT NOT NULL CHECK (btrim(explanation) <> ''),
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_ap_flux_expl ON ap_flux_explanations (tenant_id, engagement_id, lower(caption));

CREATE OR REPLACE FUNCTION ap_flux_expl_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A flux explanation cannot be changed or deleted; add a new one';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_flux_expl_fixed ON ap_flux_explanations;
CREATE TRIGGER trg_ap_flux_expl_fixed BEFORE UPDATE OR DELETE ON ap_flux_explanations FOR EACH ROW EXECUTE FUNCTION ap_flux_expl_fixed();
