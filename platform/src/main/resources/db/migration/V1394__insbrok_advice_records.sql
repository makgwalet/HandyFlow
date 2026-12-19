-- Insurance Brokerage: records of needs discussed with a client and of advice given. Typed by staff; a record only. Nothing is scored, suggested
-- or checked, and no standard is claimed. A saved record is never changed or removed: a correction is a new row that points at the original
-- (the database refuses UPDATE and DELETE on this table).
CREATE TABLE IF NOT EXISTS insbrok_advice_records (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    client_id         UUID NOT NULL,
    kind              VARCHAR(6) NOT NULL CHECK (kind IN ('NEEDS', 'ADVICE')),
    occurred_on       DATE NOT NULL,
    policy_id         UUID,
    needs_discussed   VARCHAR(2000),
    cover_considered  VARCHAR(1000),
    advice_summary    VARCHAR(2000),
    client_decision   VARCHAR(8) CHECK (client_decision IN ('ACCEPTED', 'DECLINED', 'DEFERRED')),
    correction_of_id  UUID REFERENCES insbrok_advice_records (id),
    correction_note   VARCHAR(500),
    recorded_by       UUID NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_advice_client ON insbrok_advice_records (tenant_id, client_id, occurred_on DESC);
CREATE INDEX IF NOT EXISTS idx_insbrok_advice_correction ON insbrok_advice_records (correction_of_id);

CREATE OR REPLACE FUNCTION insbrok_advice_records_frozen() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A saved advice record cannot be changed or removed; add a correction instead';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS insbrok_advice_records_no_change ON insbrok_advice_records;
CREATE TRIGGER insbrok_advice_records_no_change BEFORE UPDATE OR DELETE ON insbrok_advice_records
    FOR EACH ROW EXECUTE FUNCTION insbrok_advice_records_frozen();
