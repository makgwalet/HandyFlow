-- How a company chases overdue invoices, and the customers it does not chase. With no row a company gets the old behaviour:
-- reminders on, at 1, 3, 7, 14 and 30 days overdue, sent from 08:00 on weekdays.
CREATE TABLE IF NOT EXISTS inv_reminder_settings (
    tenant_id     UUID PRIMARY KEY,
    enabled       BOOLEAN NOT NULL DEFAULT TRUE,
    ladder        VARCHAR(40) NOT NULL DEFAULT '1,3,7,14,30',
    send_hour     SMALLINT NOT NULL DEFAULT 8 CHECK (send_hour BETWEEN 6 AND 16),
    weekdays_only BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by    UUID
);

-- A customer who is not sent overdue reminders (a dispute, a payment arrangement, a friendly account). Staff are still alerted.
CREATE TABLE IF NOT EXISTS inv_reminder_opt_out (
    tenant_id   UUID NOT NULL,
    customer_id UUID NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by  UUID,
    PRIMARY KEY (tenant_id, customer_id)
);
