-- G3: per-business gift card settings. Re-runnable. No row means gift cards are off. Turning them on needs the owner's lock numbers; there is no default.
CREATE TABLE IF NOT EXISTS pos_card_settings (
    tenant_id      UUID          NOT NULL PRIMARY KEY,
    enabled        BOOLEAN       NOT NULL DEFAULT FALSE,
    lock_failures  INTEGER,
    lock_minutes   INTEGER,
    max_single     NUMERIC(15,2),
    max_daily      NUMERIC(15,2),
    expiry_months  INTEGER,
    updated_by     UUID,
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_pos_card_settings_lock   CHECK ((lock_failures IS NULL OR lock_failures >= 1) AND (lock_minutes IS NULL OR lock_minutes >= 1)),
    CONSTRAINT ck_pos_card_settings_limits CHECK ((max_single IS NULL OR max_single > 0) AND (max_daily IS NULL OR max_daily > 0)),
    CONSTRAINT ck_pos_card_settings_expiry CHECK (expiry_months IS NULL OR expiry_months BETWEEN 1 AND 120),
    CONSTRAINT ck_pos_card_settings_on     CHECK (NOT enabled OR (lock_failures IS NOT NULL AND lock_minutes IS NOT NULL))
);
