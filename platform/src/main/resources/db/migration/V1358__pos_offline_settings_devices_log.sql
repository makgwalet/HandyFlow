-- O2: offline selling settings, the register of tills allowed to sell offline, and the log of what they send.
-- Re-runnable. Behaviour-preserving: no row in pos_offline_settings means offline selling is off, and nothing reads the other two tables yet.

CREATE TABLE IF NOT EXISTS pos_offline_settings (
    tenant_id              UUID          NOT NULL PRIMARY KEY,
    enabled                BOOLEAN       NOT NULL DEFAULT FALSE,
    max_sale_value         NUMERIC(15,2),
    max_total_value        NUMERIC(15,2),
    max_sales              INTEGER,
    max_snapshot_age_hours INTEGER,
    price_tolerance_pct    NUMERIC(5,2),
    max_clock_skew_minutes INTEGER,
    updated_by             UUID,
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_pos_offline_settings_pos CHECK (
        (max_sale_value IS NULL OR max_sale_value > 0) AND (max_total_value IS NULL OR max_total_value > 0)
        AND (max_sales IS NULL OR max_sales >= 1) AND (max_snapshot_age_hours IS NULL OR max_snapshot_age_hours >= 1)
        AND (max_clock_skew_minutes IS NULL OR max_clock_skew_minutes >= 1)),
    CONSTRAINT ck_pos_offline_settings_tol CHECK (price_tolerance_pct IS NULL OR (price_tolerance_pct >= 0 AND price_tolerance_pct <= 100)),
    CONSTRAINT ck_pos_offline_settings_on  CHECK (NOT enabled OR (max_sale_value IS NOT NULL AND max_total_value IS NOT NULL
                                                                 AND max_sales IS NOT NULL AND max_snapshot_age_hours IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS pos_offline_devices (
    id               UUID         NOT NULL PRIMARY KEY,
    tenant_id        UUID         NOT NULL,
    client_device_id VARCHAR(40)  NOT NULL,
    code             VARCHAR(8)   NOT NULL,
    name             VARCHAR(100) NOT NULL,
    till_id          UUID,
    registered_by    UUID,
    registered_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_sync_at     TIMESTAMPTZ,
    revoked_at       TIMESTAMPTZ,
    revoked_by       UUID,
    revoked_reason   VARCHAR(200),
    CONSTRAINT ck_pos_offline_devices_revoked CHECK ((revoked_at IS NULL) = (revoked_reason IS NULL))
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_pos_offline_devices_client ON pos_offline_devices (tenant_id, client_device_id);
-- the slip number prefix: two tills in one business must never share it
CREATE UNIQUE INDEX IF NOT EXISTS ux_pos_offline_devices_code   ON pos_offline_devices (tenant_id, code);

-- Every result of every uploaded sale (O4 writes here). A row is never edited after it is written except to record a manager's decision on an exception.
CREATE TABLE IF NOT EXISTS pos_offline_log (
    id                    UUID         NOT NULL PRIMARY KEY,
    tenant_id             UUID         NOT NULL,
    device_id             UUID,
    client_transaction_id VARCHAR(64),
    result                VARCHAR(12)  NOT NULL CHECK (result IN ('ACCEPTED','DUPLICATE','EXCEPTION','REJECTED')),
    reason                VARCHAR(300),
    sale_id               UUID,
    local_number          VARCHAR(30),
    sold_at               TIMESTAMPTZ,
    received_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decision              VARCHAR(12)  CHECK (decision IS NULL OR decision IN ('ACCEPTED','DISMISSED')),
    decided_by            UUID,
    decided_at            TIMESTAMPTZ,
    decision_note         VARCHAR(300)
);
CREATE INDEX IF NOT EXISTS ix_pos_offline_log_tenant ON pos_offline_log (tenant_id, received_at DESC);
CREATE INDEX IF NOT EXISTS ix_pos_offline_log_open   ON pos_offline_log (tenant_id) WHERE result = 'EXCEPTION' AND decision IS NULL;
