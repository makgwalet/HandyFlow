-- Audit Practice: engagement quality review. The reviewer is the engagement's QUALITY_REVIEWER team member (one team role per
-- person, so the reviewer is not also on the team). Points are raised, answered and cleared; the sign-off is a fixed record. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_eqr_points (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    seq           INT NOT NULL,
    point         TEXT NOT NULL CHECK (length(btrim(point)) > 0),
    status        VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'ANSWERED', 'CLEARED')),
    raised_by     UUID NOT NULL,
    raised_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    response      TEXT,
    responded_by  UUID,
    responded_at  TIMESTAMPTZ,
    cleared_by    UUID,
    cleared_at    TIMESTAMPTZ,
    CONSTRAINT ck_ap_eqr_answered CHECK (status = 'OPEN' OR (response IS NOT NULL AND length(btrim(response)) > 0))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_eqr_seq ON ap_eqr_points (engagement_id, seq);

CREATE TABLE IF NOT EXISTS ap_eqr_signoffs (
    engagement_id UUID PRIMARY KEY REFERENCES ap_engagements (id),
    tenant_id     UUID NOT NULL,
    reviewer      UUID NOT NULL,
    scope_note    TEXT NOT NULL CHECK (length(btrim(scope_note)) > 0),
    signed_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE OR REPLACE FUNCTION ap_eqr_point_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A quality review point cannot be deleted'; END IF;
    IF NEW.point IS DISTINCT FROM OLD.point OR NEW.raised_by IS DISTINCT FROM OLD.raised_by OR NEW.engagement_id IS DISTINCT FROM OLD.engagement_id THEN
        RAISE EXCEPTION 'A quality review point cannot be rewritten; raise a new one';
    END IF;
    IF EXISTS (SELECT 1 FROM ap_eqr_signoffs s WHERE s.engagement_id = OLD.engagement_id) THEN
        RAISE EXCEPTION 'The quality review has been signed off; its points cannot change';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_eqr_point_fixed ON ap_eqr_points;
CREATE TRIGGER trg_ap_eqr_point_fixed BEFORE UPDATE OR DELETE ON ap_eqr_points
    FOR EACH ROW EXECUTE FUNCTION ap_eqr_point_fixed();

CREATE OR REPLACE FUNCTION ap_eqr_point_not_after_signoff() RETURNS trigger AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM ap_eqr_signoffs s WHERE s.engagement_id = NEW.engagement_id) THEN
        RAISE EXCEPTION 'The quality review has been signed off; no more points can be raised';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_eqr_point_new ON ap_eqr_points;
CREATE TRIGGER trg_ap_eqr_point_new BEFORE INSERT ON ap_eqr_points
    FOR EACH ROW EXECUTE FUNCTION ap_eqr_point_not_after_signoff();

CREATE OR REPLACE FUNCTION ap_eqr_signoff_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A quality review sign-off cannot be changed or removed';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_eqr_signoff_fixed ON ap_eqr_signoffs;
CREATE TRIGGER trg_ap_eqr_signoff_fixed BEFORE UPDATE OR DELETE ON ap_eqr_signoffs
    FOR EACH ROW EXECUTE FUNCTION ap_eqr_signoff_fixed();
