-- V1163: guardrails for AI assistance in Internal Audit (G20, first part). There is NO model call in this patch and no provider is chosen: this only builds the
-- permissions, the per-business switch, the request log and the rule that AI sees only what the person can already open. Off by default for every business.

CREATE TABLE IF NOT EXISTS audit_ai_settings (
    tenant_id  UUID PRIMARY KEY REFERENCES tenants(id),
    enabled    BOOLEAN NOT NULL DEFAULT FALSE,
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Every AI request, allowed or refused, is logged here; the log is append-only. No prompt or answer text is stored by this patch.
CREATE TABLE IF NOT EXISTS audit_ai_requests (
    id            BIGSERIAL PRIMARY KEY,
    tenant_id     UUID NOT NULL REFERENCES tenants(id),
    user_id       UUID,
    engagement_id UUID,
    feature       VARCHAR(40) NOT NULL,
    outcome       VARCHAR(30) NOT NULL CHECK (outcome IN ('ALLOWED', 'REFUSED_OFF', 'REFUSED_NO_ENGAGEMENT', 'REFUSED_NO_ACCESS')),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_audit_ai_requests_tenant ON audit_ai_requests (tenant_id, created_at);

CREATE OR REPLACE FUNCTION audit_ai_requests_no_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_ai_requests is append-only';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_audit_ai_requests_no_change ON audit_ai_requests;
CREATE TRIGGER trg_audit_ai_requests_no_change BEFORE UPDATE OR DELETE ON audit_ai_requests
    FOR EACH ROW EXECUTE FUNCTION audit_ai_requests_no_change();

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'AUDIT_AI_USE',    'Use AI assistance on engagements the person can already open (read-only)'),
    (gen_random_uuid(), 'AUDIT_AI_MANAGE', 'Switch AI assistance on or off for the business and see its readiness and request log')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('AUDIT_AI_USE',    'internal-audit', 'ai', 'USE',    'SENSITIVE', false, 'ADMIN'),
    ('AUDIT_AI_MANAGE', 'internal-audit', 'ai', 'MANAGE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

-- Held by administrators from the start; anyone else is given them on purpose.
INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'AUDIT_ADMIN'
  JOIN permissions np ON np.name IN ('AUDIT_AI_USE', 'AUDIT_AI_MANAGE')
ON CONFLICT DO NOTHING;
