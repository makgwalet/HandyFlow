-- Audit Practice: release to client. A firm sends a client's business a copy of a document it has issued: the engagement letter, the representation
-- letter it asks the client to sign, or the audit report. The copy is a snapshot taken at release, so what the client sees never changes; a later version
-- is a new release. Workpapers are never released. Only a business with an active, unexpired link that allows documents receives anything, and it keeps
-- what it was sent even after the link ends. The business can acknowledge receipt, once. Nothing is deleted. Re-runnable.

-- The business can switch off receiving documents from a linked firm at any time. This column is not part of the consent that is fixed once a link is active.
ALTER TABLE ap_client_links ADD COLUMN IF NOT EXISTS releases_allowed BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE IF NOT EXISTS ap_client_releases (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id          UUID NOT NULL,
    client_id          UUID NOT NULL REFERENCES ap_clients (id),
    engagement_id      UUID NOT NULL REFERENCES ap_engagements (id),
    link_id            UUID NOT NULL REFERENCES ap_client_links (id),
    business_tenant_id UUID NOT NULL,
    kind               VARCHAR(24) NOT NULL CHECK (kind IN ('ENGAGEMENT_LETTER', 'REPRESENTATION_LETTER', 'AUDIT_REPORT')),
    source_id          UUID NOT NULL,
    source_version     INT NOT NULL,
    title              VARCHAR(250) NOT NULL CHECK (length(btrim(title)) > 0),
    body               TEXT NOT NULL CHECK (length(btrim(body)) > 0),
    released_by        UUID NOT NULL,
    released_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    acknowledged_by    UUID,
    acknowledged_at    TIMESTAMPTZ,
    acknowledged_note  TEXT,
    CONSTRAINT ck_ap_release_ack CHECK ((acknowledged_by IS NULL) = (acknowledged_at IS NULL)),
    CONSTRAINT ck_ap_release_not_self CHECK (business_tenant_id <> tenant_id)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ap_release_source ON ap_client_releases (tenant_id, kind, source_id);
CREATE INDEX IF NOT EXISTS ix_ap_release_business ON ap_client_releases (business_tenant_id, released_at DESC);
CREATE INDEX IF NOT EXISTS ix_ap_release_engagement ON ap_client_releases (tenant_id, engagement_id);

-- A release never changes and is never deleted. The only change allowed is the business's acknowledgement, once.
CREATE OR REPLACE FUNCTION ap_release_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'A release cannot be deleted'; END IF;
    IF NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.client_id IS DISTINCT FROM OLD.client_id OR NEW.engagement_id IS DISTINCT FROM OLD.engagement_id
       OR NEW.link_id IS DISTINCT FROM OLD.link_id OR NEW.business_tenant_id IS DISTINCT FROM OLD.business_tenant_id OR NEW.kind IS DISTINCT FROM OLD.kind
       OR NEW.source_id IS DISTINCT FROM OLD.source_id OR NEW.source_version IS DISTINCT FROM OLD.source_version OR NEW.title IS DISTINCT FROM OLD.title
       OR NEW.body IS DISTINCT FROM OLD.body OR NEW.released_by IS DISTINCT FROM OLD.released_by OR NEW.released_at IS DISTINCT FROM OLD.released_at THEN
        RAISE EXCEPTION 'A released document cannot be changed; release a new version instead';
    END IF;
    IF OLD.acknowledged_at IS NOT NULL THEN RAISE EXCEPTION 'Receipt has already been acknowledged'; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_ap_release_guard ON ap_client_releases;
CREATE TRIGGER trg_ap_release_guard BEFORE UPDATE OR DELETE ON ap_client_releases FOR EACH ROW EXECUTE FUNCTION ap_release_guard();
