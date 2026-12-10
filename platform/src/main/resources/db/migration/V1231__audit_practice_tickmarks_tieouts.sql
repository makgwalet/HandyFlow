-- Audit Practice: the firm's tick marks (a symbol and what the firm means by it) and a tie-out register on each engagement: two figures from two sources, the difference, and the explanation of any difference.
-- The firm writes every meaning (none supplied). A tick mark's meaning is fixed once created because workpapers may rely on it; it can only be switched off. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_tick_marks (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    symbol      VARCHAR(4) NOT NULL CHECK (btrim(symbol) <> '' AND symbol !~ '\s'),
    meaning     TEXT NOT NULL CHECK (btrim(meaning) <> ''),
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_by  UUID NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_tick_symbol ON ap_tick_marks (tenant_id, lower(symbol));

CREATE OR REPLACE FUNCTION ap_tick_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A tick mark cannot be deleted; switch it off instead'; END IF;
    IF NEW.symbol IS DISTINCT FROM OLD.symbol OR NEW.meaning IS DISTINCT FROM OLD.meaning OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id THEN
        RAISE EXCEPTION 'A tick mark''s symbol and meaning cannot be changed; switch it off and add a new one';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_tick_fixed ON ap_tick_marks;
CREATE TRIGGER trg_ap_tick_fixed BEFORE UPDATE OR DELETE ON ap_tick_marks FOR EACH ROW EXECUTE FUNCTION ap_tick_fixed();

CREATE TABLE IF NOT EXISTS ap_tieouts (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    seq           INT NOT NULL,
    description   TEXT NOT NULL CHECK (btrim(description) <> ''),
    workpaper_id  UUID REFERENCES ap_workpapers (id),
    label_a       VARCHAR(200) NOT NULL CHECK (btrim(label_a) <> ''),
    amount_a      NUMERIC(16, 2) NOT NULL,
    label_b       VARCHAR(200) NOT NULL CHECK (btrim(label_b) <> ''),
    amount_b      NUMERIC(16, 2) NOT NULL,
    difference    NUMERIC(16, 2) GENERATED ALWAYS AS (amount_a - amount_b) STORED,
    explanation   TEXT,
    tick_id       UUID REFERENCES ap_tick_marks (id),
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by    UUID,
    updated_at    TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_tieout_seq ON ap_tieouts (engagement_id, seq);
CREATE INDEX IF NOT EXISTS ix_ap_tieout_engagement ON ap_tieouts (tenant_id, engagement_id);

-- A tie-out tied to a locked workpaper cannot be changed or removed.
CREATE OR REPLACE FUNCTION ap_tieout_guard() RETURNS trigger AS $$
DECLARE wp UUID; st VARCHAR(10);
BEGIN
    wp := CASE WHEN TG_OP = 'INSERT' THEN NEW.workpaper_id ELSE OLD.workpaper_id END;
    IF wp IS NOT NULL THEN
        SELECT status INTO st FROM ap_workpapers WHERE id = wp;
        IF st = 'LOCKED' THEN RAISE EXCEPTION 'A tie-out on a locked workpaper cannot be changed'; END IF;
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_tieout_guard ON ap_tieouts;
CREATE TRIGGER trg_ap_tieout_guard BEFORE INSERT OR UPDATE OR DELETE ON ap_tieouts FOR EACH ROW EXECUTE FUNCTION ap_tieout_guard();
