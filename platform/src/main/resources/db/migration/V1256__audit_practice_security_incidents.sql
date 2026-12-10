-- Audit Practice: a firm-wide register of security compromises (lost device, unauthorised access, malware, data loss...),
-- with the dates the firm tells the Information Regulator and the people affected, if it does. The firm decides what to report and when;
-- the register only records. Details and recorded dates cannot be changed or cleared, and nothing is deleted. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_security_incidents (
    id                      UUID PRIMARY KEY,
    tenant_id               UUID NOT NULL,
    reference               VARCHAR(20) NOT NULL,
    kind                    VARCHAR(30) NOT NULL CHECK (kind IN ('UNAUTHORISED_ACCESS','LOST_OR_STOLEN_DEVICE','MALWARE','DATA_LOSS','MISDIRECTED_DISCLOSURE','OTHER')),
    description             TEXT NOT NULL CHECK (length(btrim(description)) > 0),
    discovered_on           DATE NOT NULL,
    occurred_on             DATE,
    personal_info           VARCHAR(10) NOT NULL DEFAULT 'UNKNOWN' CHECK (personal_info IN ('YES','NO','UNKNOWN')),
    status                  VARCHAR(12) NOT NULL DEFAULT 'ASSESSING' CHECK (status IN ('ASSESSING','CONTAINED','CLOSED')),
    regulator_notified_on   DATE,
    subjects_notified_on    DATE,
    closing_note            TEXT,
    created_by              UUID NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ap_security_incident_ref UNIQUE (tenant_id, reference),
    CONSTRAINT ck_ap_security_incident_dates CHECK (
        (occurred_on IS NULL OR occurred_on <= discovered_on)
        AND (regulator_notified_on IS NULL OR regulator_notified_on >= discovered_on)
        AND (subjects_notified_on IS NULL OR subjects_notified_on >= discovered_on)
        AND (status <> 'CLOSED' OR (closing_note IS NOT NULL AND length(btrim(closing_note)) > 0)))
);
CREATE INDEX IF NOT EXISTS idx_ap_security_incidents_tenant ON ap_security_incidents (tenant_id, status);

CREATE TABLE IF NOT EXISTS ap_security_incident_events (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    incident_id     UUID NOT NULL REFERENCES ap_security_incidents (id),
    action          VARCHAR(30) NOT NULL,
    on_date         DATE,
    note            TEXT,
    by_user         UUID NOT NULL,
    at              TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ap_security_incident_events ON ap_security_incident_events (tenant_id, incident_id);

CREATE OR REPLACE FUNCTION ap_security_incident_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A security incident record cannot be deleted'; END IF;
    IF NEW.kind IS DISTINCT FROM OLD.kind OR NEW.description IS DISTINCT FROM OLD.description OR NEW.discovered_on IS DISTINCT FROM OLD.discovered_on
       OR NEW.occurred_on IS DISTINCT FROM OLD.occurred_on OR NEW.reference IS DISTINCT FROM OLD.reference THEN
        RAISE EXCEPTION 'The details of a security incident record cannot be changed';
    END IF;
    IF (OLD.regulator_notified_on IS NOT NULL AND NEW.regulator_notified_on IS DISTINCT FROM OLD.regulator_notified_on)
       OR (OLD.subjects_notified_on IS NOT NULL AND NEW.subjects_notified_on IS DISTINCT FROM OLD.subjects_notified_on)
       OR (OLD.closing_note IS NOT NULL AND NEW.closing_note IS DISTINCT FROM OLD.closing_note) THEN
        RAISE EXCEPTION 'A recorded date or closing note cannot be changed or cleared';
    END IF;
    IF OLD.personal_info <> 'UNKNOWN' AND NEW.personal_info IS DISTINCT FROM OLD.personal_info THEN
        RAISE EXCEPTION 'Once assessed, whether personal information was involved cannot be changed';
    END IF;
    IF (OLD.status = 'CLOSED' AND NEW.status <> 'CLOSED') OR (OLD.status = 'CONTAINED' AND NEW.status = 'ASSESSING') THEN
        RAISE EXCEPTION 'A security incident cannot go back to an earlier status';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_security_incident_fixed ON ap_security_incidents;
CREATE TRIGGER trg_ap_security_incident_fixed BEFORE UPDATE OR DELETE ON ap_security_incidents
    FOR EACH ROW EXECUTE FUNCTION ap_security_incident_fixed();

CREATE OR REPLACE FUNCTION ap_security_incident_events_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The security incident history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_security_incident_events_fixed ON ap_security_incident_events;
CREATE TRIGGER trg_ap_security_incident_events_fixed BEFORE UPDATE OR DELETE ON ap_security_incident_events
    FOR EACH ROW EXECUTE FUNCTION ap_security_incident_events_fixed();
