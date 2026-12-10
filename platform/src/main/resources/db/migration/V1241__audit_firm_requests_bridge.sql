-- A firm's request list (PBC) can send an item into a linked business's evidence requests, so the firm stops running requests in two places.
-- Over an active, unexpired link only, and only if the business allows requests from linked firms (it can switch that off per link at any time).
-- The business answers in its normal requests inbox; the firm sees the status, reads the files sent in answer to that request, and approves or sends back.
-- A bridged request is one row here, never deleted; one request per firm request item. Re-runnable.

ALTER TABLE ap_client_links ADD COLUMN IF NOT EXISTS requests_allowed BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE IF NOT EXISTS audit_firm_requests (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID NOT NULL,
    firm_tenant_id UUID NOT NULL,
    engagement_id  UUID NOT NULL,
    pbc_item_id    UUID NOT NULL,
    link_id        UUID NOT NULL,
    request_id     UUID NOT NULL UNIQUE REFERENCES audit_evidence_requests (id),
    created_by     UUID NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_audit_firm_req_not_self CHECK (tenant_id <> firm_tenant_id)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_firm_req_item ON audit_firm_requests (firm_tenant_id, pbc_item_id);
CREATE INDEX IF NOT EXISTS ix_audit_firm_req_engagement ON audit_firm_requests (firm_tenant_id, engagement_id);
CREATE INDEX IF NOT EXISTS ix_audit_firm_req_business ON audit_firm_requests (tenant_id);

CREATE OR REPLACE FUNCTION audit_firm_requests_fixed() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A bridged request cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_audit_firm_requests_fixed ON audit_firm_requests;
CREATE TRIGGER trg_audit_firm_requests_fixed BEFORE UPDATE OR DELETE ON audit_firm_requests FOR EACH ROW EXECUTE FUNCTION audit_firm_requests_fixed();
