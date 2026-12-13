-- Contract usage per organisation per month (counted, never enforced yet), and per-organisation switches for optional
-- contract features. No row in contract_feature_overrides means the feature is on, so nothing changes until someone sets one.
CREATE TABLE IF NOT EXISTS contract_usage (
    tenant_id UUID        NOT NULL,
    period    DATE        NOT NULL,            -- first day of the month, South African calendar
    metric    VARCHAR(40) NOT NULL,
    quantity  BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id, period, metric)
);

CREATE TABLE IF NOT EXISTS contract_feature_overrides (
    tenant_id UUID        NOT NULL,
    feature   VARCHAR(40) NOT NULL,
    enabled   BOOLEAN     NOT NULL,
    note      VARCHAR(200),
    set_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, feature)
);
