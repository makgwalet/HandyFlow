-- Audit Practice: a log of who opened a workpaper and who downloaded a report from the firm's engagement files.
-- Views are written by the server. Downloads are built in the browser, so those entries are reported by the browser (source CLIENT).
-- Append-only: an entry cannot be changed or deleted. Re-runnable.
CREATE TABLE IF NOT EXISTS ap_access_log (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    user_id         UUID NOT NULL,
    engagement_id   UUID,
    entity_type     VARCHAR(30) NOT NULL CHECK (entity_type IN ('WORKPAPER','INSPECTION_REPORT','TIME_REPORT')),
    entity_id       UUID,
    action          VARCHAR(10) NOT NULL CHECK (action IN ('VIEW','EXPORT')),
    source          VARCHAR(10) NOT NULL DEFAULT 'SERVER' CHECK (source IN ('SERVER','CLIENT')),
    logged_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ap_access_log_engagement ON ap_access_log (tenant_id, engagement_id, logged_at DESC);
CREATE INDEX IF NOT EXISTS idx_ap_access_log_recent ON ap_access_log (tenant_id, logged_at DESC);

CREATE OR REPLACE FUNCTION ap_access_log_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'An access log entry cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_access_log_fixed ON ap_access_log;
CREATE TRIGGER trg_ap_access_log_fixed BEFORE UPDATE OR DELETE ON ap_access_log
    FOR EACH ROW EXECUTE FUNCTION ap_access_log_fixed();
