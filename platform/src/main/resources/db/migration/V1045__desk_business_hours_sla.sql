-- Desk phase 2a: business-hours SLA. Additive; existing tickets and companies keep wall-clock SLA.

CREATE TABLE desk_business_calendar (
    tenant_id          UUID PRIMARY KEY,
    time_zone          VARCHAR(60) NOT NULL DEFAULT 'Africa/Johannesburg',
    work_start         TIME        NOT NULL DEFAULT '08:00',
    work_end           TIME        NOT NULL DEFAULT '17:00',
    work_days          VARCHAR(40) NOT NULL DEFAULT 'MON,TUE,WED,THU,FRI',
    use_business_hours BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_at         TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_desk_cal_hours CHECK (work_end > work_start)
);

CREATE TABLE desk_holidays (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL,
    holiday_date DATE         NOT NULL,
    name         VARCHAR(120) NOT NULL,
    CONSTRAINT uq_desk_holiday UNIQUE (tenant_id, holiday_date)
);

-- The policy that applied when the ticket was created or last re-prioritised.
ALTER TABLE desk_tickets
    ADD COLUMN first_response_due_at   TIMESTAMP,
    ADD COLUMN first_response_breached BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN sla_first_response_hours INTEGER,
    ADD COLUMN sla_resolution_hours     INTEGER,
    ADD COLUMN sla_business_hours       BOOLEAN NOT NULL DEFAULT FALSE;
