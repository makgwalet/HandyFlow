-- Interaction log: every contact the agency handles for a client (call, chat, email ...).
-- It is the basis for billing and service levels, so it is append-only: rows cannot be deleted, and the facts of a row
-- (who, when, channel, outcome, how long) cannot be changed. Only the caller's personal details and the notes can be
-- cleared later (POPIA removal).
CREATE TABLE IF NOT EXISTS booka_interactions (
    id               uuid PRIMARY KEY,
    tenant_id        uuid NOT NULL,
    client_id        uuid NOT NULL,
    channel          varchar(12) NOT NULL,
    direction        varchar(3) NOT NULL,
    outcome          varchar(16) NOT NULL,
    caller_name      varchar(200),
    caller_phone     varchar(50),
    started_at       timestamptz NOT NULL,
    duration_seconds integer NOT NULL DEFAULT 0,
    notes            varchar(2000),
    agent_id         uuid,
    agent_name       varchar(200),
    logged_at        timestamptz NOT NULL DEFAULT now(),
    anonymised_at    timestamptz,
    CONSTRAINT ck_booka_interaction_channel CHECK (channel IN ('CALL','CHAT','EMAIL','WHATSAPP','SMS','OTHER')),
    CONSTRAINT ck_booka_interaction_direction CHECK (direction IN ('IN','OUT')),
    CONSTRAINT ck_booka_interaction_outcome CHECK (outcome IN ('BOOKED','RESCHEDULED','CANCELLED','MESSAGE_TAKEN','INFO_GIVEN','TRANSFERRED','SPAM','OTHER')),
    CONSTRAINT ck_booka_interaction_duration CHECK (duration_seconds >= 0 AND duration_seconds <= 36000)
);
CREATE INDEX IF NOT EXISTS idx_booka_interactions_client ON booka_interactions (tenant_id, client_id, started_at DESC);

CREATE OR REPLACE FUNCTION booka_interactions_append_only() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'The interaction log cannot be deleted from' USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.id <> OLD.id OR NEW.tenant_id <> OLD.tenant_id OR NEW.client_id <> OLD.client_id OR NEW.channel <> OLD.channel
       OR NEW.direction <> OLD.direction OR NEW.outcome <> OLD.outcome OR NEW.started_at <> OLD.started_at
       OR NEW.duration_seconds <> OLD.duration_seconds OR NEW.agent_id IS DISTINCT FROM OLD.agent_id
       OR NEW.agent_name IS DISTINCT FROM OLD.agent_name OR NEW.logged_at <> OLD.logged_at THEN
        RAISE EXCEPTION 'The facts of an interaction cannot be changed' USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_booka_interactions_append_only ON booka_interactions;
CREATE TRIGGER trg_booka_interactions_append_only BEFORE UPDATE OR DELETE ON booka_interactions
    FOR EACH ROW EXECUTE FUNCTION booka_interactions_append_only();
