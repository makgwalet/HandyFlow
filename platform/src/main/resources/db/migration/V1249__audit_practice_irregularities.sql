-- Audit Practice: a register of suspected reportable irregularities and non-compliance with laws and regulations,
-- with the dates the firm sends its reports. The firm decides what is reportable; the register only records.
-- Dates, once recorded, cannot be changed or cleared, and nothing is deleted. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_irregularities (
    id                      UUID PRIMARY KEY,
    tenant_id               UUID NOT NULL,
    engagement_id           UUID NOT NULL REFERENCES ap_engagements (id),
    reference               VARCHAR(20) NOT NULL,
    category                VARCHAR(30) NOT NULL CHECK (category IN ('REPORTABLE_IRREGULARITY', 'NOCLAR')),
    description             TEXT NOT NULL CHECK (length(btrim(description)) > 0),
    identified_on           DATE NOT NULL,
    status                  VARCHAR(20) NOT NULL DEFAULT 'ASSESSING' CHECK (status IN ('ASSESSING', 'NOT_REPORTABLE', 'REPORTED', 'CLOSED')),
    first_report_sent_on    DATE,
    board_notified_on       DATE,
    second_report_sent_on   DATE,
    second_report_outcome   VARCHAR(30) CHECK (second_report_outcome IS NULL OR second_report_outcome IN ('NO_IRREGULARITY', 'RESOLVED', 'CONTINUING')),
    conclusion_note         TEXT,
    created_by              UUID NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ap_irregularity_ref UNIQUE (tenant_id, reference),
    CONSTRAINT ck_ap_irregularity_order CHECK (
        (board_notified_on IS NULL OR (first_report_sent_on IS NOT NULL AND board_notified_on >= first_report_sent_on))
        AND (second_report_sent_on IS NULL OR (first_report_sent_on IS NOT NULL AND second_report_sent_on >= first_report_sent_on))
        AND ((second_report_sent_on IS NULL) = (second_report_outcome IS NULL)))
);
CREATE INDEX IF NOT EXISTS idx_ap_irregularities_tenant ON ap_irregularities (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_ap_irregularities_engagement ON ap_irregularities (tenant_id, engagement_id);

CREATE TABLE IF NOT EXISTS ap_irregularity_history (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    irregularity_id UUID NOT NULL REFERENCES ap_irregularities (id),
    action          VARCHAR(30) NOT NULL,
    on_date         DATE,
    note            TEXT,
    by_user         UUID NOT NULL,
    at              TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ap_irregularity_history ON ap_irregularity_history (tenant_id, irregularity_id);

CREATE OR REPLACE FUNCTION ap_irregularity_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'An irregularity record cannot be deleted'; END IF;
    IF NEW.category IS DISTINCT FROM OLD.category OR NEW.description IS DISTINCT FROM OLD.description OR NEW.identified_on IS DISTINCT FROM OLD.identified_on
       OR NEW.engagement_id IS DISTINCT FROM OLD.engagement_id OR NEW.reference IS DISTINCT FROM OLD.reference THEN
        RAISE EXCEPTION 'The details of an irregularity record cannot be changed';
    END IF;
    IF (OLD.first_report_sent_on IS NOT NULL AND NEW.first_report_sent_on IS DISTINCT FROM OLD.first_report_sent_on)
       OR (OLD.board_notified_on IS NOT NULL AND NEW.board_notified_on IS DISTINCT FROM OLD.board_notified_on)
       OR (OLD.second_report_sent_on IS NOT NULL AND NEW.second_report_sent_on IS DISTINCT FROM OLD.second_report_sent_on)
       OR (OLD.second_report_outcome IS NOT NULL AND NEW.second_report_outcome IS DISTINCT FROM OLD.second_report_outcome)
       OR (OLD.conclusion_note IS NOT NULL AND NEW.conclusion_note IS DISTINCT FROM OLD.conclusion_note) THEN
        RAISE EXCEPTION 'A recorded date or conclusion cannot be changed or cleared';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_irregularity_fixed ON ap_irregularities;
CREATE TRIGGER trg_ap_irregularity_fixed BEFORE UPDATE OR DELETE ON ap_irregularities
    FOR EACH ROW EXECUTE FUNCTION ap_irregularity_fixed();

CREATE OR REPLACE FUNCTION ap_irregularity_history_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The irregularity history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_irregularity_history_fixed ON ap_irregularity_history;
CREATE TRIGGER trg_ap_irregularity_history_fixed BEFORE UPDATE OR DELETE ON ap_irregularity_history
    FOR EACH ROW EXECUTE FUNCTION ap_irregularity_history_fixed();
