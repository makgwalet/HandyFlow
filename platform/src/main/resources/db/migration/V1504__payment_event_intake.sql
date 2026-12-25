-- V1504: shared payment-event intake, part 1 (owner decision 0800 series, "Events payment webhook", patch 1013).
-- Provider-independent: a company's callback address (an unguessable token, only its hash kept) with its own signing secret (encrypted, shown once),
-- and the events received on it. An event is kept only after its signature was proved, stored redacted before anything acts on it, and is unique per
-- provider event ID, so a retry is recognised. Nothing reads these rows yet and no public path uses them (part 1 builds the store and the checks only).
-- The body, its hash and who it belongs to can never change; only the handling columns can. Rows are never deleted. Safe to run twice.

CREATE TABLE IF NOT EXISTS payment_event_endpoints (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL REFERENCES tenants(id),
    provider         VARCHAR(30)  NOT NULL CHECK (provider ~ '^[A-Z][A-Z0-9_]{1,29}$'),
    label            VARCHAR(100) NOT NULL,
    token_hash       CHAR(64)     NOT NULL,
    token_prefix     VARCHAR(12)  NOT NULL,
    secret_enc       TEXT         NOT NULL,
    scheme           VARCHAR(30)  NOT NULL CHECK (scheme IN ('HMAC_SHA256_BODY', 'HMAC_SHA256_TIMESTAMPED')),
    signature_header VARCHAR(64)  NOT NULL CHECK (signature_header ~ '^[A-Za-z][A-Za-z0-9-]{1,63}$'),
    timestamp_header VARCHAR(64)  CHECK (timestamp_header IS NULL OR timestamp_header ~ '^[A-Za-z][A-Za-z0-9-]{1,63}$'),
    event_id_path    VARCHAR(100) NOT NULL CHECK (event_id_path ~ '^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*){0,5}$'),
    type_path        VARCHAR(100) CHECK (type_path IS NULL OR type_path ~ '^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*){0,5}$'),
    reference_path   VARCHAR(100) CHECK (reference_path IS NULL OR reference_path ~ '^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*){0,5}$'),
    status           VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'REVOKED')),
    created_by       UUID,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    revoked_by       UUID,
    revoked_at       TIMESTAMPTZ,
    last_received_at TIMESTAMPTZ,
    rejected_count   INTEGER      NOT NULL DEFAULT 0 CHECK (rejected_count >= 0),
    last_rejected_at TIMESTAMPTZ,
    CONSTRAINT chk_pee_timestamped CHECK (scheme <> 'HMAC_SHA256_TIMESTAMPED' OR timestamp_header IS NOT NULL),
    CONSTRAINT chk_pee_revoked CHECK (status = 'ACTIVE' OR revoked_at IS NOT NULL)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_pee_token_hash ON payment_event_endpoints (token_hash);
CREATE INDEX IF NOT EXISTS idx_pee_tenant ON payment_event_endpoints (tenant_id, provider);

CREATE TABLE IF NOT EXISTS payment_events (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID         NOT NULL REFERENCES tenants(id),
    endpoint_id         UUID         NOT NULL REFERENCES payment_event_endpoints(id),
    provider            VARCHAR(30)  NOT NULL,
    provider_event_id   VARCHAR(100) NOT NULL,
    event_type          VARCHAR(100),
    payment_reference   VARCHAR(100),
    body_sha256         CHAR(64)     NOT NULL,
    redacted_body       TEXT         NOT NULL,
    received_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    handling            VARCHAR(14)  NOT NULL DEFAULT 'RECEIVED' CHECK (handling IN ('RECEIVED', 'UNMATCHED', 'FAILED', 'CONTRADICTORY', 'DONE', 'IGNORED')),
    handled_by          UUID,
    handled_at          TIMESTAMPTZ,
    handled_note        VARCHAR(500),
    conflict_count      INTEGER      NOT NULL DEFAULT 0 CHECK (conflict_count >= 0),
    last_conflict_sha256 CHAR(64),
    CONSTRAINT uq_payment_event UNIQUE (tenant_id, provider, provider_event_id),
    CONSTRAINT chk_pev_closed CHECK (handling NOT IN ('DONE', 'IGNORED') OR (handled_at IS NOT NULL AND handled_note IS NOT NULL AND btrim(handled_note) <> ''))
);
CREATE INDEX IF NOT EXISTS idx_pev_queue ON payment_events (tenant_id, received_at DESC) WHERE handling IN ('UNMATCHED', 'FAILED', 'CONTRADICTORY');
CREATE INDEX IF NOT EXISTS idx_pev_reference ON payment_events (tenant_id, payment_reference) WHERE payment_reference IS NOT NULL;

CREATE OR REPLACE FUNCTION payment_events_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'A received payment event cannot be deleted.' USING ERRCODE = '23514';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.endpoint_id IS DISTINCT FROM OLD.endpoint_id
       OR NEW.provider IS DISTINCT FROM OLD.provider OR NEW.provider_event_id IS DISTINCT FROM OLD.provider_event_id
       OR NEW.event_type IS DISTINCT FROM OLD.event_type OR NEW.payment_reference IS DISTINCT FROM OLD.payment_reference
       OR NEW.body_sha256 IS DISTINCT FROM OLD.body_sha256 OR NEW.redacted_body IS DISTINCT FROM OLD.redacted_body
       OR NEW.received_at IS DISTINCT FROM OLD.received_at THEN
        RAISE EXCEPTION 'A received payment event cannot be changed; only how it was handled can.' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_payment_events_guard ON payment_events;
CREATE TRIGGER trg_payment_events_guard BEFORE UPDATE OR DELETE ON payment_events FOR EACH ROW EXECUTE FUNCTION payment_events_guard();
