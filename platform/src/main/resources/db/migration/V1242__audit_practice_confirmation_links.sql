-- Audit Practice: confirmation network. The firm gives a third party a one-time link; the third party answers on a page with no login;
-- the answer waits for the firm to review it and accept it into the register. Re-runnable. No existing table is changed.

CREATE TABLE IF NOT EXISTS ap_confirmation_links (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL,
    confirmation_id UUID NOT NULL REFERENCES ap_confirmations (id),
    token_hash      VARCHAR(64) NOT NULL,
    show_amount     BOOLEAN NOT NULL DEFAULT FALSE,
    status          VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ANSWERED', 'REVOKED')),
    expires_at      TIMESTAMPTZ NOT NULL,
    answered_at     TIMESTAMPTZ,
    created_by      UUID NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at      TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_conf_link_token ON ap_confirmation_links (token_hash);
CREATE INDEX IF NOT EXISTS ix_ap_conf_link_conf ON ap_confirmation_links (tenant_id, confirmation_id);
-- Only one live link per confirmation; a new link means revoking the old one first.
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_conf_link_active ON ap_confirmation_links (confirmation_id) WHERE status = 'ACTIVE';

CREATE TABLE IF NOT EXISTS ap_confirmation_responses (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL,
    confirmation_id UUID NOT NULL REFERENCES ap_confirmations (id),
    link_id         UUID NOT NULL UNIQUE REFERENCES ap_confirmation_links (id),
    agrees          BOOLEAN NOT NULL,
    amount          NUMERIC(16, 2),
    responder_name  VARCHAR(200) NOT NULL,
    responder_role  VARCHAR(200),
    comment         TEXT,
    received_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    review_status   VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (review_status IN ('PENDING', 'ACCEPTED', 'DISMISSED')),
    reviewed_by     UUID,
    reviewed_at     TIMESTAMPTZ,
    review_note     TEXT,
    CONSTRAINT ck_ap_conf_resp_who CHECK (btrim(responder_name) <> ''),
    CONSTRAINT ck_ap_conf_resp_dismiss CHECK (review_status <> 'DISMISSED' OR (review_note IS NOT NULL AND btrim(review_note) <> '')),
    CONSTRAINT ck_ap_conf_resp_review CHECK (review_status = 'PENDING' OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS ix_ap_conf_resp_conf ON ap_confirmation_responses (tenant_id, confirmation_id);

-- A response is what the third party said: only the firm's review fields may change, and only while it is pending.
CREATE OR REPLACE FUNCTION ap_conf_resp_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'A confirmation response cannot be deleted';
    END IF;
    IF OLD.review_status <> 'PENDING' THEN
        RAISE EXCEPTION 'A reviewed confirmation response cannot be changed';
    END IF;
    IF NEW.confirmation_id IS DISTINCT FROM OLD.confirmation_id OR NEW.link_id IS DISTINCT FROM OLD.link_id OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id
       OR NEW.agrees IS DISTINCT FROM OLD.agrees OR NEW.amount IS DISTINCT FROM OLD.amount OR NEW.responder_name IS DISTINCT FROM OLD.responder_name
       OR NEW.responder_role IS DISTINCT FROM OLD.responder_role OR NEW.comment IS DISTINCT FROM OLD.comment OR NEW.received_at IS DISTINCT FROM OLD.received_at THEN
        RAISE EXCEPTION 'What the other party said cannot be changed';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS ap_conf_resp_guard ON ap_confirmation_responses;
CREATE TRIGGER ap_conf_resp_guard BEFORE UPDATE OR DELETE ON ap_confirmation_responses FOR EACH ROW EXECUTE FUNCTION ap_conf_resp_guard();
