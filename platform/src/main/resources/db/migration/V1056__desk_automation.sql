-- Desk automation: rules that act on tickets when something happens, and a log of what they did.

CREATE TABLE desk_automation_rules (
    id             UUID         NOT NULL,
    tenant_id      UUID         NOT NULL,
    name           VARCHAR(100) NOT NULL,
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    sort_order     INT          NOT NULL DEFAULT 0,
    trigger_event  VARCHAR(30)  NOT NULL CHECK (trigger_event IN ('TICKET_CREATED','CUSTOMER_REPLIED','STATUS_CHANGED')),
    cond_channel   VARCHAR(20),
    cond_type      VARCHAR(30),
    cond_priority  VARCHAR(10),
    cond_category  UUID,
    cond_text      VARCHAR(100),
    cond_status    VARCHAR(30),
    actions        TEXT         NOT NULL,
    created_by     UUID,
    created_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_desk_automation_rules PRIMARY KEY (id)
);
CREATE INDEX idx_desk_automation_rules_tenant ON desk_automation_rules (tenant_id, trigger_event, active, sort_order);

-- One row per rule that matched a ticket. rule_name is copied so the log survives a deleted rule.
CREATE TABLE desk_automation_runs (
    id            UUID         NOT NULL,
    tenant_id     UUID         NOT NULL,
    rule_id       UUID,
    rule_name     VARCHAR(100) NOT NULL,
    ticket_id     UUID         NOT NULL,
    trigger_event VARCHAR(30)  NOT NULL,
    outcome       VARCHAR(10)  NOT NULL CHECK (outcome IN ('OK','PARTIAL','FAILED')),
    detail        VARCHAR(1000),
    created_at    TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_desk_automation_runs PRIMARY KEY (id)
);
CREATE INDEX idx_desk_automation_runs_tenant ON desk_automation_runs (tenant_id, created_at DESC);
CREATE INDEX idx_desk_automation_runs_ticket ON desk_automation_runs (ticket_id);
