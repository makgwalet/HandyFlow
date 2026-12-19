-- Insurance Brokerage: a record of the people who act for the brokerage and of the training they log. Record only: nothing is checked against
-- any regulator, no standard is named, there are no targets or pass/fail, and no reminders are sent. The reference field is whatever staff type.
-- An ended representative is final. Training entries are add-only; a wrong one is voided with a reason and left out of totals.
CREATE TABLE IF NOT EXISTS insbrok_representatives (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    person_name   VARCHAR(120) NOT NULL,
    user_id       UUID,
    role_title    VARCHAR(80) NOT NULL,
    reference     VARCHAR(60),
    start_date    DATE NOT NULL,
    end_date      DATE,
    status        VARCHAR(9) NOT NULL DEFAULT 'ACTIVE',
    created_by    UUID,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_reps ON insbrok_representatives (tenant_id, status);

CREATE TABLE IF NOT EXISTS insbrok_training (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    representative_id UUID NOT NULL,
    activity          VARCHAR(200) NOT NULL,
    provider          VARCHAR(120),
    completed_on      DATE NOT NULL,
    hours             NUMERIC(6,2) NOT NULL CHECK (hours > 0),
    status            VARCHAR(8) NOT NULL DEFAULT 'RECORDED',
    void_reason       VARCHAR(500),
    created_by        UUID,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_insbrok_training ON insbrok_training (tenant_id, representative_id, completed_on DESC);

-- expiry_window_days: how far ahead "ends soon" looks. yearly_hours_note: a number the company chooses to show; it is a note, not a target.
CREATE TABLE IF NOT EXISTS insbrok_governance_settings (
    tenant_id          UUID PRIMARY KEY,
    expiry_window_days INT NOT NULL DEFAULT 60,
    yearly_hours_note  NUMERIC(6,2),
    updated_by         UUID,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
