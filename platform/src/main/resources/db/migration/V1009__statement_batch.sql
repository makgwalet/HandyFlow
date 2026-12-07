-- V1009: which customers were sent a month-end statement for which period, so a second run never mails them twice.
CREATE TABLE IF NOT EXISTS inv_statement_sent (
    tenant_id   UUID        NOT NULL,
    customer_id UUID        NOT NULL,
    period_to   DATE        NOT NULL,
    queued_by   UUID,
    queued_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tenant_id, customer_id, period_to)
);
