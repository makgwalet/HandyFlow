-- Audit Practice: communications to management and to those charged with governance, with the points raised and the responses.
-- The firm writes its own letters; this records them. Once issued, a communication and the points in it cannot be changed or deleted;
-- responses and the state of each point are added as dated entries. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_communications (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    engagement_id   UUID NOT NULL REFERENCES ap_engagements (id),
    reference       VARCHAR(20) NOT NULL,
    kind            VARCHAR(30) NOT NULL CHECK (kind IN ('MANAGEMENT_LETTER', 'GOVERNANCE_COMMUNICATION')),
    title           VARCHAR(200) NOT NULL CHECK (length(btrim(title)) > 0),
    addressee       VARCHAR(200) NOT NULL CHECK (length(btrim(addressee)) > 0),
    summary         TEXT,
    status          VARCHAR(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ISSUED')),
    issued_on       DATE,
    issued_by       UUID,
    created_by      UUID NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ap_communication_ref UNIQUE (tenant_id, reference),
    CONSTRAINT ck_ap_communication_issued CHECK ((status = 'ISSUED') = (issued_on IS NOT NULL AND issued_by IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_ap_communications_engagement ON ap_communications (tenant_id, engagement_id);

CREATE TABLE IF NOT EXISTS ap_communication_points (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    communication_id UUID NOT NULL REFERENCES ap_communications (id),
    seq             INTEGER NOT NULL,
    category        VARCHAR(30) NOT NULL CHECK (category IN ('CONTROL_DEFICIENCY', 'AUDIT_MATTER', 'OTHER')),
    severity        VARCHAR(10) NOT NULL CHECK (severity IN ('HIGH', 'MEDIUM', 'LOW')),
    matter          TEXT NOT NULL CHECK (length(btrim(matter)) > 0),
    recommendation  TEXT,
    status          VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESPONDED', 'RESOLVED')),
    CONSTRAINT uq_ap_communication_point UNIQUE (communication_id, seq)
);
CREATE INDEX IF NOT EXISTS idx_ap_communication_points_tenant ON ap_communication_points (tenant_id, communication_id);

CREATE TABLE IF NOT EXISTS ap_communication_point_events (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    point_id        UUID NOT NULL REFERENCES ap_communication_points (id),
    action          VARCHAR(10) NOT NULL CHECK (action IN ('RESPONSE', 'RESOLVED', 'REOPENED')),
    on_date         DATE NOT NULL,
    note            TEXT NOT NULL CHECK (length(btrim(note)) > 0),
    by_user         UUID NOT NULL,
    at              TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ap_communication_events ON ap_communication_point_events (tenant_id, point_id);

CREATE OR REPLACE FUNCTION ap_communication_fixed() RETURNS trigger AS $$
BEGIN
    IF OLD.status = 'ISSUED' THEN
        IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'An issued communication cannot be deleted'; END IF;
        RAISE EXCEPTION 'An issued communication cannot be changed';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_communication_fixed ON ap_communications;
CREATE TRIGGER trg_ap_communication_fixed BEFORE UPDATE OR DELETE ON ap_communications
    FOR EACH ROW EXECUTE FUNCTION ap_communication_fixed();

-- Points: free while the communication is a draft; after issue only the status may move, and a point is never deleted.
CREATE OR REPLACE FUNCTION ap_communication_point_fixed() RETURNS trigger AS $$
DECLARE parent_status VARCHAR(10);
BEGIN
    SELECT status INTO parent_status FROM ap_communications WHERE id = OLD.communication_id;
    IF parent_status = 'ISSUED' THEN
        IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A point in an issued communication cannot be deleted'; END IF;
        IF NEW.category IS DISTINCT FROM OLD.category OR NEW.severity IS DISTINCT FROM OLD.severity OR NEW.matter IS DISTINCT FROM OLD.matter
           OR NEW.recommendation IS DISTINCT FROM OLD.recommendation OR NEW.seq IS DISTINCT FROM OLD.seq OR NEW.communication_id IS DISTINCT FROM OLD.communication_id THEN
            RAISE EXCEPTION 'A point in an issued communication cannot be changed';
        END IF;
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_communication_point_fixed ON ap_communication_points;
CREATE TRIGGER trg_ap_communication_point_fixed BEFORE UPDATE OR DELETE ON ap_communication_points
    FOR EACH ROW EXECUTE FUNCTION ap_communication_point_fixed();

CREATE OR REPLACE FUNCTION ap_communication_event_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A recorded response cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_communication_event_fixed ON ap_communication_point_events;
CREATE TRIGGER trg_ap_communication_event_fixed BEFORE UPDATE OR DELETE ON ap_communication_point_events
    FOR EACH ROW EXECUTE FUNCTION ap_communication_event_fixed();
