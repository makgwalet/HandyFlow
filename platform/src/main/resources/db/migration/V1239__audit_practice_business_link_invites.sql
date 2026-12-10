-- Audit Practice: a business can start the link to its audit firm. The business creates a one-time code, says how long access lasts and
-- may add a scope note; that is its consent. A firm enters the code against one of its clients, and an active link is made with the
-- business's consent as given. Only the code's fingerprint is stored. A code is used once, can be cancelled while unused, and is never deleted. Re-runnable.

CREATE TABLE IF NOT EXISTS ap_business_link_invites (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_tenant_id UUID NOT NULL,
    status             VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'USED', 'CANCELLED')),
    code_hash          CHAR(64) NOT NULL,
    code_expires_at    TIMESTAMPTZ NOT NULL,
    access_days        INT NOT NULL CHECK (access_days BETWEEN 1 AND 366),
    scope_note         TEXT,
    created_by         UUID NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    used_by_tenant     UUID,
    used_link_id       UUID REFERENCES ap_client_links (id),
    used_at            TIMESTAMPTZ,
    cancelled_at       TIMESTAMPTZ,
    CONSTRAINT ck_ap_binv_used CHECK (status <> 'USED' OR (used_by_tenant IS NOT NULL AND used_link_id IS NOT NULL AND used_at IS NOT NULL)),
    CONSTRAINT ck_ap_binv_cancelled CHECK (status <> 'CANCELLED' OR cancelled_at IS NOT NULL),
    CONSTRAINT ck_ap_binv_not_self CHECK (used_by_tenant IS NULL OR used_by_tenant <> business_tenant_id)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_binv_code ON ap_business_link_invites (code_hash);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_binv_open ON ap_business_link_invites (business_tenant_id) WHERE status = 'PENDING';

-- An invite moves from PENDING to USED or CANCELLED and never back. The code, the period, the note and who created it never change. It is never deleted.
CREATE OR REPLACE FUNCTION ap_binv_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A link invite cannot be deleted'; END IF;
    IF NEW.business_tenant_id IS DISTINCT FROM OLD.business_tenant_id OR NEW.code_hash IS DISTINCT FROM OLD.code_hash
       OR NEW.code_expires_at IS DISTINCT FROM OLD.code_expires_at OR NEW.access_days IS DISTINCT FROM OLD.access_days
       OR NEW.scope_note IS DISTINCT FROM OLD.scope_note OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
        RAISE EXCEPTION 'The code, the period, the note and who created the invite cannot be changed';
    END IF;
    IF OLD.status <> 'PENDING' THEN RAISE EXCEPTION 'An invite that has been used or cancelled cannot be changed'; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_binv_guard ON ap_business_link_invites;
CREATE TRIGGER trg_ap_binv_guard BEFORE UPDATE OR DELETE ON ap_business_link_invites FOR EACH ROW EXECUTE FUNCTION ap_binv_guard();
