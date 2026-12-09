-- Audit Practice: engagement letters (versioned; issued and signed text is never edited), time entries and a budget per engagement.
-- Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_engagement_letters (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID NOT NULL,
    engagement_id  UUID NOT NULL REFERENCES ap_engagements (id),
    version        INT NOT NULL,
    body           TEXT NOT NULL,
    status         VARCHAR(12) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ISSUED', 'SIGNED', 'SUPERSEDED')),
    created_by     UUID NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    issued_by      UUID,
    issued_at      TIMESTAMPTZ,
    signed_on      DATE,
    signed_by_name VARCHAR(200),
    signed_by_title VARCHAR(120),
    signed_reference VARCHAR(200),
    superseded_at  TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_letter_version ON ap_engagement_letters (engagement_id, version);
-- At most one letter is open (a draft, or issued and not yet signed or replaced) at a time.
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_letter_one_open ON ap_engagement_letters (engagement_id) WHERE status IN ('DRAFT', 'ISSUED');

CREATE OR REPLACE FUNCTION ap_letter_text_is_fixed() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN RAISE EXCEPTION 'An issued engagement letter cannot be deleted'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status <> 'DRAFT' AND NEW.body IS DISTINCT FROM OLD.body THEN
        RAISE EXCEPTION 'The text of an issued engagement letter cannot be changed; write a new version';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_ap_letter_fixed ON ap_engagement_letters;
CREATE TRIGGER trg_ap_letter_fixed BEFORE UPDATE OR DELETE ON ap_engagement_letters
    FOR EACH ROW EXECUTE FUNCTION ap_letter_text_is_fixed();

CREATE TABLE IF NOT EXISTS ap_engagement_budget (
    engagement_id UUID PRIMARY KEY REFERENCES ap_engagements (id),
    tenant_id     UUID NOT NULL,
    budget_hours  NUMERIC(10, 2) CHECK (budget_hours IS NULL OR budget_hours >= 0),
    budget_fee    NUMERIC(14, 2) CHECK (budget_fee IS NULL OR budget_fee >= 0),
    updated_by    UUID,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS ap_time_entries (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    engagement_id UUID NOT NULL REFERENCES ap_engagements (id),
    user_id       UUID NOT NULL,
    work_date     DATE NOT NULL,
    hours         NUMERIC(5, 2) NOT NULL CHECK (hours > 0 AND hours <= 24),
    description   VARCHAR(500),
    billable      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ap_time_engagement ON ap_time_entries (tenant_id, engagement_id, work_date);
CREATE INDEX IF NOT EXISTS idx_ap_time_user_day ON ap_time_entries (tenant_id, user_id, work_date);
