-- Messages the agency takes for a client (caller wants the client to call back, etc.).
-- A message is emailed to the client's contact, shown in the client portal, and marked read there.
CREATE TABLE booka_messages (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL,
    client_id       uuid NOT NULL,
    caller_name     varchar(200) NOT NULL,
    caller_phone    varchar(50),
    caller_email    varchar(255),
    body            text NOT NULL,
    urgency         varchar(10) NOT NULL DEFAULT 'NORMAL',
    status          varchar(10) NOT NULL DEFAULT 'NEW',
    taken_by        uuid,
    taken_by_name   varchar(200),
    taken_at        timestamptz NOT NULL DEFAULT now(),
    emailed_at      timestamptz,
    read_at         timestamptz,
    read_by         varchar(255),
    nudge_count     integer NOT NULL DEFAULT 0,
    nudged_at       timestamptz,
    closed_at       timestamptz,
    closed_by_name  varchar(200),
    anonymised_at   timestamptz,
    CONSTRAINT ck_booka_message_urgency CHECK (urgency IN ('NORMAL','URGENT')),
    CONSTRAINT ck_booka_message_status CHECK (status IN ('NEW','READ','CLOSED')),
    CONSTRAINT ck_booka_message_phone_or_email CHECK (caller_phone IS NOT NULL OR caller_email IS NOT NULL OR anonymised_at IS NOT NULL)
);
CREATE INDEX idx_booka_messages_client ON booka_messages (tenant_id, client_id, taken_at DESC);
CREATE INDEX idx_booka_messages_unread ON booka_messages (taken_at) WHERE status = 'NEW';
