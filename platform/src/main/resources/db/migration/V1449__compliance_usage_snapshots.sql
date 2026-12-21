-- Compliance Services CS-10: one row per practice per day with how much of the module is used. Measures only; nothing is limited.
CREATE TABLE IF NOT EXISTS compliance_usage_snapshots (
    tenant_id          UUID    NOT NULL,
    snapshot_date      DATE    NOT NULL,
    active_clients     INTEGER NOT NULL DEFAULT 0,
    staff_users        INTEGER NOT NULL DEFAULT 0,
    portal_users       INTEGER NOT NULL DEFAULT 0,
    active_agreements  INTEGER NOT NULL DEFAULT 0,
    sms_month          INTEGER NOT NULL DEFAULT 0,
    quotes_month       INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id, snapshot_date)
);
