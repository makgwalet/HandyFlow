-- Desk phase 2b: SLA warning rules and a history of warnings and breaches. Additive; no rules means no warnings.

CREATE TABLE desk_escalation_rules (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID        NOT NULL,
    clock         VARCHAR(20) NOT NULL CHECK (clock IN ('FIRST_RESPONSE','RESOLUTION')),
    percent       INTEGER     NOT NULL CHECK (percent BETWEEN 1 AND 99),
    notify_target VARCHAR(20) NOT NULL CHECK (notify_target IN ('ASSIGNEE','ADMIN')),
    CONSTRAINT uq_desk_escalation_rule UNIQUE (tenant_id, clock, percent)
);

CREATE TABLE desk_sla_events (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID        NOT NULL,
    ticket_id  UUID        NOT NULL,
    clock      VARCHAR(20) NOT NULL CHECK (clock IN ('FIRST_RESPONSE','RESOLUTION')),
    kind       VARCHAR(10) NOT NULL CHECK (kind IN ('WARNING','BREACH')),
    percent    INTEGER     NOT NULL,
    created_at TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_desk_sla_event UNIQUE (ticket_id, clock, percent)
);
CREATE INDEX idx_desk_sla_events_ticket ON desk_sla_events (tenant_id, ticket_id, created_at);
