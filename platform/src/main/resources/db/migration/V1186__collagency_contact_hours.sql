-- Collections Agency: configurable contact-hours rule. Off by default; nothing changes until switched on.
-- The permitted hours, the Sunday rule and the legal source are settings, not code, so counsel can confirm and change them.
CREATE TABLE IF NOT EXISTS collagency_contact_rules (
    tenant_id           UUID PRIMARY KEY,
    enabled             BOOLEAN NOT NULL DEFAULT FALSE,
    earliest_hour       SMALLINT NOT NULL DEFAULT 6,
    latest_hour         SMALLINT NOT NULL DEFAULT 21,
    allow_sunday        BOOLEAN NOT NULL DEFAULT FALSE,
    zone                VARCHAR(60) NOT NULL DEFAULT 'Africa/Johannesburg',
    source_note         TEXT,
    verified_by_counsel BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_collagency_contact_hours CHECK (earliest_hour BETWEEN 0 AND 23 AND latest_hour BETWEEN 1 AND 24 AND earliest_hour < latest_hour)
);
