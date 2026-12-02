-- Desk: new ticket numbers (HD-2026-000123), automatic reopening on a customer reply, linked follow-up tickets.
-- Existing TKT-0001 style numbers are not touched.

ALTER TABLE desk_settings
    ADD COLUMN ticket_prefix       VARCHAR(6)  NOT NULL DEFAULT 'HD' CHECK (ticket_prefix ~ '^[A-Z]{2,6}$'),
    ADD COLUMN reopen_window_days  INTEGER     NOT NULL DEFAULT 7   CHECK (reopen_window_days BETWEEN 0 AND 90),
    ADD COLUMN reopen_sla_policy   VARCHAR(10) NOT NULL DEFAULT 'RESTART' CHECK (reopen_sla_policy IN ('RESTART','CONTINUE'));

-- One counter per company and year. Taking the next number is one atomic upsert, so numbers are never reused
-- (even when tickets are deleted) and two tickets created together cannot share one.
CREATE TABLE desk_ticket_counters (
    tenant_id  UUID    NOT NULL,
    year       INTEGER NOT NULL,
    last_value BIGINT  NOT NULL,
    PRIMARY KEY (tenant_id, year)
);

-- Carry the highest legacy sequence nowhere: the new format has its own counter and the legacy numbers stay as they are.

ALTER TABLE desk_tickets
    ADD COLUMN parent_ticket_id  UUID,
    ADD COLUMN reopen_count      INTEGER   NOT NULL DEFAULT 0,
    ADD COLUMN last_reopened_at  TIMESTAMP;
CREATE INDEX idx_desk_tickets_parent ON desk_tickets (tenant_id, parent_ticket_id) WHERE parent_ticket_id IS NOT NULL;

CREATE TABLE desk_reopen_events (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID        NOT NULL,
    ticket_id   UUID        NOT NULL,
    from_status VARCHAR(30) NOT NULL,
    resolved_at TIMESTAMP,
    reason      VARCHAR(40) NOT NULL,
    comment_id  UUID,
    created_at  TIMESTAMP   NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_desk_reopen_events_ticket ON desk_reopen_events (tenant_id, ticket_id, created_at);

-- A ticket that is reopened gets a fresh set of SLA warnings: events are now per reopening cycle.
ALTER TABLE desk_sla_events ADD COLUMN cycle INTEGER NOT NULL DEFAULT 0;
ALTER TABLE desk_sla_events DROP CONSTRAINT uq_desk_sla_event;
ALTER TABLE desk_sla_events ADD CONSTRAINT uq_desk_sla_event UNIQUE (ticket_id, cycle, clock, percent);
