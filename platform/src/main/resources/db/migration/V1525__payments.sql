-- Shared payments (owner decision of 23 December 2026: a reusable, provider-independent capability, not a billing-only callback).
-- Adds tables only. Nothing is charged by this migration, and no provider is switched on.
--
-- No card number, expiry date or security code is ever stored. A saved card is the provider's token (encrypted), its brand and its last four digits.
-- payment_events (V1504) stays what it is: notifications to a company's OWN merchant account, found by the company's address. The events here come
-- to HandyFlow's account, where the company is only known after the event is matched to a payment that we started.
--
-- ROLLBACK (export the tables first when real money has moved; billing_payments keeps what was paid on invoices):
--   DROP TABLE payment_reviews, payment_refunds, payment_provider_events, payment_transactions, payment_methods;
--   DROP FUNCTION payment_provider_events_keep();
--   DELETE FROM flyway_schema_history WHERE version = '1525';

CREATE TABLE payment_methods (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL REFERENCES tenants (id),
    provider      VARCHAR(30) NOT NULL,
    live          BOOLEAN NOT NULL,
    token_enc     TEXT NOT NULL,
    fingerprint   CHAR(64) NOT NULL,
    payer_email   VARCHAR(255) NOT NULL,
    brand         VARCHAR(30),
    last4         CHAR(4) CHECK (last4 ~ '^[0-9]{4}$'),
    status        VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'REMOVED')),
    consent_by    UUID NOT NULL,
    consent_at    TIMESTAMPTZ NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    removed_by    UUID,
    removed_at    TIMESTAMPTZ
);
COMMENT ON COLUMN payment_methods.fingerprint IS 'SHA-256 of the provider''s own identifier for the card: the same card saved twice is one row.';
COMMENT ON COLUMN payment_methods.consent_at IS 'When a person of the company agreed that HandyFlow may charge this card for its invoices.';
-- One saved card per company: the newest replaces the one before.
CREATE UNIQUE INDEX ux_payment_methods_active ON payment_methods (tenant_id) WHERE status = 'ACTIVE';

CREATE TABLE payment_transactions (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL REFERENCES tenants (id),
    owner_kind      VARCHAR(40) NOT NULL,
    owner_id        UUID,
    kind            VARCHAR(10) NOT NULL CHECK (kind IN ('SESSION', 'CHARGE')),
    automatic       BOOLEAN NOT NULL DEFAULT FALSE,
    provider        VARCHAR(30) NOT NULL,
    live            BOOLEAN NOT NULL,
    reference       VARCHAR(60) NOT NULL UNIQUE,
    amount          NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    currency        CHAR(3) NOT NULL DEFAULT 'ZAR',
    status          VARCHAR(10) NOT NULL CHECK (status IN ('CREATED', 'PENDING', 'UNKNOWN', 'SUCCEEDED', 'FAILED', 'REVIEW')),
    allocated       BOOLEAN NOT NULL DEFAULT FALSE,
    received_amount NUMERIC(12,2),
    refunded_amount NUMERIC(12,2) NOT NULL DEFAULT 0,
    failure         VARCHAR(200),
    action_url      VARCHAR(500),
    method_id       UUID REFERENCES payment_methods (id),
    save_method     BOOLEAN NOT NULL DEFAULT FALSE,
    payer_email     VARCHAR(255) NOT NULL,
    requested_by    UUID,
    created_at      TIMESTAMPTZ NOT NULL,
    checked_at      TIMESTAMPTZ,
    settled_at      TIMESTAMPTZ,
    CHECK (refunded_amount >= 0 AND refunded_amount <= COALESCE(received_amount, 0)),
    CHECK (status <> 'SUCCEEDED' OR received_amount = amount)
);
COMMENT ON COLUMN payment_transactions.status IS 'UNKNOWN: the provider did not answer, so it may or may not have been charged. REVIEW: money came in that does not fit; a person decides.';
CREATE INDEX idx_payment_transactions_owner ON payment_transactions (owner_kind, owner_id, created_at);
CREATE INDEX idx_payment_transactions_open  ON payment_transactions (created_at) WHERE status IN ('CREATED', 'PENDING', 'UNKNOWN');
-- A card is never charged for something while an earlier charge for it has no answer yet.
CREATE UNIQUE INDEX ux_payment_transactions_one_open_charge ON payment_transactions (owner_kind, owner_id) WHERE kind = 'CHARGE' AND status IN ('CREATED', 'PENDING', 'UNKNOWN');

CREATE TABLE payment_provider_events (
    id             UUID PRIMARY KEY,
    provider       VARCHAR(30) NOT NULL,
    event_key      VARCHAR(150) NOT NULL,
    event_type     VARCHAR(60) NOT NULL,
    kind           VARCHAR(10) NOT NULL CHECK (kind IN ('PAYMENT', 'REFUND', 'DISPUTE', 'OTHER')),
    refund_state   VARCHAR(10),
    refund_id      VARCHAR(100),
    refund_amount  NUMERIC(12,2),
    reference      VARCHAR(100),
    live           BOOLEAN,
    body_sha256    CHAR(64) NOT NULL,
    redacted_body  TEXT NOT NULL,
    handling       VARCHAR(10) NOT NULL DEFAULT 'RECEIVED' CHECK (handling IN ('RECEIVED', 'DONE', 'IGNORED', 'REVIEW')),
    note           VARCHAR(300),
    attempts       INTEGER NOT NULL DEFAULT 0,
    repeats        INTEGER NOT NULL DEFAULT 0,
    payment_id     UUID REFERENCES payment_transactions (id),
    received_at    TIMESTAMPTZ NOT NULL,
    handled_at     TIMESTAMPTZ,
    UNIQUE (provider, event_key)
);
CREATE INDEX idx_payment_provider_events_open ON payment_provider_events (received_at) WHERE handling = 'RECEIVED';
CREATE FUNCTION payment_provider_events_keep() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'payment events are never deleted'; END IF;
    IF (NEW.provider, NEW.event_key, NEW.event_type, NEW.reference, NEW.live, NEW.body_sha256, NEW.redacted_body, NEW.received_at)
       IS DISTINCT FROM (OLD.provider, OLD.event_key, OLD.event_type, OLD.reference, OLD.live, OLD.body_sha256, OLD.redacted_body, OLD.received_at)
    THEN RAISE EXCEPTION 'a payment event cannot be changed, only how it was handled'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_payment_provider_events_keep BEFORE UPDATE OR DELETE ON payment_provider_events FOR EACH ROW EXECUTE FUNCTION payment_provider_events_keep();

CREATE TABLE payment_refunds (
    id                 UUID PRIMARY KEY,
    payment_id         UUID NOT NULL REFERENCES payment_transactions (id),
    tenant_id          UUID NOT NULL REFERENCES tenants (id),
    amount             NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    reason             VARCHAR(500) NOT NULL,
    status             VARCHAR(10) NOT NULL CHECK (status IN ('REQUESTED', 'REJECTED', 'SENDING', 'PENDING', 'UNKNOWN', 'DONE', 'FAILED')),
    provider_refund_id VARCHAR(100),
    failure            VARCHAR(200),
    requested_by       UUID NOT NULL REFERENCES admin_users (id),
    requested_at       TIMESTAMPTZ NOT NULL,
    decided_by         UUID REFERENCES admin_users (id),
    decided_at         TIMESTAMPTZ,
    self_approved      BOOLEAN NOT NULL DEFAULT FALSE,
    settled_at         TIMESTAMPTZ,
    CHECK ((status = 'REQUESTED') = (decided_by IS NULL)),
    CHECK (decided_by IS DISTINCT FROM requested_by OR self_approved OR status = 'REJECTED')
);
CREATE INDEX idx_payment_refunds_payment ON payment_refunds (payment_id);

CREATE TABLE payment_reviews (
    id          UUID PRIMARY KEY,
    reason      VARCHAR(30) NOT NULL,
    detail      VARCHAR(500) NOT NULL,
    event_id    UUID REFERENCES payment_provider_events (id),
    payment_id  UUID REFERENCES payment_transactions (id),
    tenant_id   UUID REFERENCES tenants (id),
    status      VARCHAR(6) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
    created_at  TIMESTAMPTZ NOT NULL,
    closed_by   UUID,
    closed_at   TIMESTAMPTZ,
    note        VARCHAR(500)
);
CREATE INDEX idx_payment_reviews_open ON payment_reviews (created_at) WHERE status = 'OPEN';
