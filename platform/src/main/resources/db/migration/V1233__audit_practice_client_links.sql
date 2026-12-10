-- Audit Practice: the link between a firm's client and the client's own HandyFlow business, made only with the business's consent.
-- The firm creates a one-time code for a client; an authorised person in the business enters it, sees which firm is asking, and accepts for a stated period.
-- The business can end the link at any time, and so can the firm. Only the code's fingerprint is stored. By itself a link shares nothing: what the firm may read is decided by later steps. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_client_links (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID NOT NULL,
    client_id          UUID NOT NULL REFERENCES ap_clients (id),
    status             VARCHAR(8) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIVE', 'ENDED')),
    code_hash          CHAR(64) NOT NULL,
    code_expires_at    TIMESTAMPTZ NOT NULL,
    business_tenant_id UUID,
    consented_by       UUID,
    consented_at       TIMESTAMPTZ,
    expires_at         TIMESTAMPTZ,
    scope_note         TEXT,
    ended_at           TIMESTAMPTZ,
    ended_by           UUID,
    ended_by_side      VARCHAR(8) CHECK (ended_by_side IN ('BUSINESS', 'FIRM')),
    ended_reason       TEXT,
    created_by         UUID NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ap_link_not_self CHECK (business_tenant_id IS NULL OR business_tenant_id <> tenant_id),
    CONSTRAINT ck_ap_link_active CHECK (status = 'PENDING' OR (business_tenant_id IS NOT NULL AND consented_by IS NOT NULL AND consented_at IS NOT NULL AND expires_at IS NOT NULL)),
    CONSTRAINT ck_ap_link_ended CHECK (status <> 'ENDED' OR (ended_at IS NOT NULL AND ended_by_side IS NOT NULL AND ended_reason IS NOT NULL AND btrim(ended_reason) <> ''))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_link_code ON ap_client_links (code_hash);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_link_open ON ap_client_links (tenant_id, client_id) WHERE status IN ('PENDING', 'ACTIVE');
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_link_business ON ap_client_links (tenant_id, business_tenant_id) WHERE status = 'ACTIVE';
CREATE INDEX IF NOT EXISTS ix_ap_link_business ON ap_client_links (business_tenant_id) WHERE business_tenant_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS ap_client_link_events (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id  UUID NOT NULL,
    link_id    UUID NOT NULL REFERENCES ap_client_links (id),
    action     VARCHAR(10) NOT NULL CHECK (action IN ('INVITED', 'ACCEPTED', 'ENDED', 'CANCELLED')),
    side       VARCHAR(8) NOT NULL CHECK (side IN ('BUSINESS', 'FIRM')),
    by_user    UUID NOT NULL,
    note       TEXT,
    at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_ap_link_events ON ap_client_link_events (tenant_id, link_id, at);

CREATE OR REPLACE FUNCTION ap_link_events_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The link history cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_link_events_fixed ON ap_client_link_events;
CREATE TRIGGER trg_ap_link_events_fixed BEFORE UPDATE OR DELETE ON ap_client_link_events FOR EACH ROW EXECUTE FUNCTION ap_link_events_fixed();

-- A link moves PENDING to ACTIVE or ENDED, and ACTIVE to ENDED, and never back. Once consented, who consented, when, for how long and the scope are fixed. A link is never deleted.
CREATE OR REPLACE FUNCTION ap_link_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A client link cannot be deleted'; END IF;
    IF NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.client_id IS DISTINCT FROM OLD.client_id OR NEW.code_hash IS DISTINCT FROM OLD.code_hash
       OR NEW.code_expires_at IS DISTINCT FROM OLD.code_expires_at OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
        RAISE EXCEPTION 'The client, the code and who created the link cannot be changed';
    END IF;
    IF OLD.status = 'ENDED' THEN RAISE EXCEPTION 'An ended link cannot be changed'; END IF;
    IF OLD.status = 'ACTIVE' AND (NEW.business_tenant_id IS DISTINCT FROM OLD.business_tenant_id OR NEW.consented_by IS DISTINCT FROM OLD.consented_by
       OR NEW.consented_at IS DISTINCT FROM OLD.consented_at OR NEW.expires_at IS DISTINCT FROM OLD.expires_at OR NEW.scope_note IS DISTINCT FROM OLD.scope_note) THEN
        RAISE EXCEPTION 'The consent given for a link cannot be changed; end it and link again';
    END IF;
    IF OLD.status = 'ACTIVE' AND NEW.status = 'PENDING' THEN RAISE EXCEPTION 'A link cannot go back to pending'; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_link_guard ON ap_client_links;
CREATE TRIGGER trg_ap_link_guard BEFORE UPDATE OR DELETE ON ap_client_links FOR EACH ROW EXECUTE FUNCTION ap_link_guard();
