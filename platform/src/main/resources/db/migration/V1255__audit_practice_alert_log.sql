-- Audit Practice: which file-assembly and retention reminders were emailed, so the same reminder is not sent every day. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_alert_log (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    engagement_id   UUID NOT NULL,
    kind            VARCHAR(30) NOT NULL CHECK (kind IN ('ASSEMBLY_DUE_SOON','ASSEMBLY_OVERDUE','RETENTION_ENDING')),
    sent_on         DATE NOT NULL,
    recipients      INTEGER NOT NULL CHECK (recipients > 0)
);
CREATE INDEX IF NOT EXISTS idx_ap_alert_log ON ap_alert_log (tenant_id, engagement_id, kind, sent_on DESC);
