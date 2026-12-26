-- Payment events, clearing old stored bodies (patch 1021). Owner decision (26 Dec 2026): clear the stored body text 365 days after an event was
-- closed (handled by hand or ignored). Only the body text goes. The event record, its hash, reference and handling history are always kept.
-- The guard now allows exactly one change to the body: from the text to nothing, on a closed event, with the time recorded. It can never be put back.
-- Safe to run twice.
ALTER TABLE payment_events ALTER COLUMN redacted_body DROP NOT NULL;
ALTER TABLE payment_events ADD COLUMN IF NOT EXISTS body_cleared_at TIMESTAMPTZ;
ALTER TABLE payment_events DROP CONSTRAINT IF EXISTS chk_pev_body_or_cleared;
ALTER TABLE payment_events ADD CONSTRAINT chk_pev_body_or_cleared CHECK ((redacted_body IS NOT NULL AND body_cleared_at IS NULL) OR (redacted_body IS NULL AND body_cleared_at IS NOT NULL));

CREATE OR REPLACE FUNCTION payment_events_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'A received payment event cannot be deleted.' USING ERRCODE = '23514';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.endpoint_id IS DISTINCT FROM OLD.endpoint_id
       OR NEW.provider IS DISTINCT FROM OLD.provider OR NEW.provider_event_id IS DISTINCT FROM OLD.provider_event_id
       OR NEW.event_type IS DISTINCT FROM OLD.event_type OR NEW.payment_reference IS DISTINCT FROM OLD.payment_reference
       OR NEW.body_sha256 IS DISTINCT FROM OLD.body_sha256 OR NEW.received_at IS DISTINCT FROM OLD.received_at THEN
        RAISE EXCEPTION 'A received payment event cannot be changed; only how it was handled can.' USING ERRCODE = '23514';
    END IF;
    IF NEW.redacted_body IS DISTINCT FROM OLD.redacted_body OR NEW.body_cleared_at IS DISTINCT FROM OLD.body_cleared_at THEN
        -- the one allowed change: the body text goes, once, from a closed event, and the time is recorded
        IF NOT (OLD.redacted_body IS NOT NULL AND NEW.redacted_body IS NULL AND OLD.body_cleared_at IS NULL AND NEW.body_cleared_at IS NOT NULL
                AND OLD.handling IN ('DONE', 'IGNORED') AND NEW.handling = OLD.handling) THEN
            RAISE EXCEPTION 'A received payment event cannot be changed; only how it was handled can.' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
