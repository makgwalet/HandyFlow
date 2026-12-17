-- G2: gift cards and store credit (decision OD-11). Re-runnable. Nothing uses these tables until G3 and no existing behaviour changes.
-- A card's code is never stored: only a keyed hash and the last four. Entries are append-only; the balance is their sum.

CREATE TABLE IF NOT EXISTS pos_cards (
    id                UUID          NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID          NOT NULL,
    kind              VARCHAR(14)   NOT NULL,
    code_hash         VARCHAR(64)   NOT NULL,
    last_four         VARCHAR(4)    NOT NULL,
    status            VARCHAR(10)   NOT NULL DEFAULT 'PENDING',
    face_value        NUMERIC(15,2) NOT NULL,
    balance           NUMERIC(15,2) NOT NULL DEFAULT 0,        -- cache of the sum of entries, changed only with an entry, under a row lock
    customer_id       UUID,
    source_sale_id    UUID,
    source_refund_id  UUID,
    expires_at        TIMESTAMPTZ,
    issued_by         UUID,
    issued_by_name    VARCHAR(255),
    issued_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    activated_at      TIMESTAMPTZ,
    cancelled_by      UUID,
    cancelled_at      TIMESTAMPTZ,
    cancel_reason     VARCHAR(200),
    failed_lookups    INTEGER       NOT NULL DEFAULT 0,
    locked_until      TIMESTAMPTZ,
    CONSTRAINT uq_pos_cards_hash   UNIQUE (tenant_id, code_hash),
    CONSTRAINT ck_pos_cards_kind   CHECK (kind IN ('GIFT_CARD', 'STORE_CREDIT')),
    CONSTRAINT ck_pos_cards_status CHECK (status IN ('PENDING', 'ACTIVE', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT ck_pos_cards_face   CHECK (face_value > 0),
    CONSTRAINT ck_pos_cards_balance CHECK (balance >= 0),
    CONSTRAINT ck_pos_cards_last4  CHECK (char_length(last_four) = 4),
    CONSTRAINT ck_pos_cards_misses CHECK (failed_lookups >= 0),
    -- Store credit always belongs to a customer; an active card was activated; a cancelled card says who, when and why.
    CONSTRAINT ck_pos_cards_credit    CHECK (kind <> 'STORE_CREDIT' OR customer_id IS NOT NULL),
    CONSTRAINT ck_pos_cards_active    CHECK (status <> 'ACTIVE' OR activated_at IS NOT NULL),
    CONSTRAINT ck_pos_cards_cancelled CHECK (status <> 'CANCELLED' OR (cancelled_at IS NOT NULL AND cancel_reason IS NOT NULL AND btrim(cancel_reason) <> '')),
    -- A cancelled or expired card holds nothing: the remainder was taken off by an entry.
    CONSTRAINT ck_pos_cards_closed_zero CHECK (status NOT IN ('CANCELLED', 'EXPIRED') OR balance = 0)
);
CREATE INDEX IF NOT EXISTS ix_pos_cards_tenant_status ON pos_cards (tenant_id, status);
CREATE INDEX IF NOT EXISTS ix_pos_cards_customer      ON pos_cards (tenant_id, customer_id) WHERE customer_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_pos_cards_expiry        ON pos_cards (tenant_id, expires_at) WHERE status = 'ACTIVE' AND expires_at IS NOT NULL;

CREATE TABLE IF NOT EXISTS pos_card_entries (
    id               UUID          NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID          NOT NULL,
    card_id          UUID          NOT NULL REFERENCES pos_cards(id),
    entry_type       VARCHAR(14)   NOT NULL,
    amount           NUMERIC(15,2) NOT NULL,
    reference_id     UUID,
    reason           VARCHAR(200),
    created_by       UUID,
    created_by_name  VARCHAR(255),
    approved_by      UUID,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    idempotency_key  VARCHAR(120)  NOT NULL,
    CONSTRAINT uq_pos_card_entries_key UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT ck_pos_card_entries_type CHECK (entry_type IN ('ISSUE', 'ACTIVATE', 'REDEEM', 'RETURN_TO_CARD', 'ADJUST', 'EXPIRE', 'CANCEL')),
    -- The sign says which way the money moved.
    CONSTRAINT ck_pos_card_entries_sign CHECK (
        (entry_type = 'ISSUE'          AND amount > 0) OR
        (entry_type = 'ACTIVATE'       AND amount = 0) OR
        (entry_type = 'RETURN_TO_CARD' AND amount > 0) OR
        (entry_type = 'REDEEM'         AND amount < 0) OR
        (entry_type IN ('EXPIRE', 'CANCEL') AND amount <= 0) OR
        (entry_type = 'ADJUST'         AND amount <> 0)),
    -- A manual adjustment always has a reason and a second person.
    CONSTRAINT ck_pos_card_entries_adjust CHECK (entry_type <> 'ADJUST' OR
        (reason IS NOT NULL AND btrim(reason) <> '' AND approved_by IS NOT NULL AND approved_by IS DISTINCT FROM created_by))
);
CREATE INDEX IF NOT EXISTS ix_pos_card_entries_card ON pos_card_entries (card_id, created_at);
CREATE INDEX IF NOT EXISTS ix_pos_card_entries_ref  ON pos_card_entries (tenant_id, reference_id) WHERE reference_id IS NOT NULL;

-- Entries are append-only: no edit and no delete, by anyone, through any route.
CREATE OR REPLACE FUNCTION pos_card_entries_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'pos_card_entries is append-only';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_pos_card_entries_append_only ON pos_card_entries;
CREATE TRIGGER trg_pos_card_entries_append_only BEFORE UPDATE OR DELETE ON pos_card_entries
    FOR EACH ROW EXECUTE FUNCTION pos_card_entries_append_only();

-- Permissions (names for the owner to confirm). Not granted to any role automatically: issuing and adjusting stored value is a new power.
INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by) VALUES
    (gen_random_uuid(), 'POS_CARD_ISSUE',    'Issue, activate and cancel gift cards and store credit', false, 'pos', 'card',    'ISSUE',  'FINANCIAL', false, 'ADMIN'),
    (gen_random_uuid(), 'POS_CARD_ADJUST',   'Adjust a gift card or store credit balance by hand',     false, 'pos', 'card',    'ADJUST', 'FINANCIAL', true,  'ADMIN'),
    (gen_random_uuid(), 'POS_LOYALTY_ADMIN', 'Manage loyalty rules, members and promotions',            false, 'pos', 'loyalty', 'ADMIN',  'NORMAL',    false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;
