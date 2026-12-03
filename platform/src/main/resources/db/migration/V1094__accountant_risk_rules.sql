-- V1094: versioned client-risk rules with an approval history. Until a rule set is approved the suggestions use the built-in
-- default weights and are labelled as not approved. No rule set can be approved until a compliance officer is named.
-- Recorded assessments are kept as they were, with the rule version used; a later rule change never rewrites them.
-- Two new permissions go to roles holding ACCOUNTANT_SIGNOFF. Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ACCOUNTANT_RISK_RULES_MANAGE',  'Propose and submit a new version of the client risk rules, and name the compliance officer'),
    (gen_random_uuid(), 'ACCOUNTANT_RISK_RULES_APPROVE', 'Approve or reject a submitted version of the client risk rules')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('ACCOUNTANT_RISK_RULES_MANAGE',  'accountant', 'risk_rules', 'MANAGE',  'SENSITIVE', false, 'ADMIN'),
    ('ACCOUNTANT_RISK_RULES_APPROVE', 'accountant', 'risk_rules', 'APPROVE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_SIGNOFF'
  JOIN permissions np ON np.name IN ('ACCOUNTANT_RISK_RULES_MANAGE', 'ACCOUNTANT_RISK_RULES_APPROVE')
ON CONFLICT DO NOTHING;

-- The named compliance officer. No row, or a blank name, means not named.
CREATE TABLE IF NOT EXISTS acc_risk_settings (
    tenant_id          UUID PRIMARY KEY,
    officer_name       VARCHAR(150),
    officer_user_id    UUID,                 -- when set, only this user can approve rule sets
    appointment_ref    VARCHAR(200),
    named_by           UUID,
    named_at           TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS acc_risk_rule_sets (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id           UUID NOT NULL,
    version             INTEGER NOT NULL,
    status              VARCHAR(12) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED')),
    effective_from      DATE NOT NULL,
    summary             VARCHAR(300) NOT NULL,
    medium_from         INTEGER NOT NULL CHECK (medium_from >= 1),
    high_from           INTEGER NOT NULL,
    high_risk_countries VARCHAR(600) NOT NULL DEFAULT '',   -- comma-separated two-letter codes
    created_by          UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    submitted_at        TIMESTAMPTZ,
    officer_name        VARCHAR(150),      -- the officer named at the moment of approval
    approved_on         DATE,
    decided_by          UUID,
    decided_at          TIMESTAMPTZ,
    reject_reason       VARCHAR(500),
    UNIQUE (tenant_id, version),
    CHECK (high_from > medium_from)
);

CREATE TABLE IF NOT EXISTS acc_risk_rule_weights (
    rule_set_id UUID NOT NULL REFERENCES acc_risk_rule_sets (id) ON DELETE CASCADE,
    factor_key  VARCHAR(40) NOT NULL,
    points      INTEGER NOT NULL CHECK (points BETWEEN 0 AND 10),
    PRIMARY KEY (rule_set_id, factor_key)
);

CREATE TABLE IF NOT EXISTS acc_risk_rule_events (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    rule_set_id UUID NOT NULL REFERENCES acc_risk_rule_sets (id) ON DELETE CASCADE,
    action      VARCHAR(12) NOT NULL,
    note        VARCHAR(500),
    acted_by    UUID,
    acted_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_risk_rule_events_set ON acc_risk_rule_events (rule_set_id, acted_at);

-- A risk assessment someone chose to record. Kept exactly as it was, with the rules it used (rule_version NULL = built-in defaults).
CREATE TABLE IF NOT EXISTS acc_risk_assessments (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    client_id     UUID NOT NULL REFERENCES acc_clients (id) ON DELETE CASCADE,
    score         INTEGER NOT NULL,
    suggested     VARCHAR(10) NOT NULL,
    rating_then   VARCHAR(10),
    rule_version  INTEGER,
    rules_approved BOOLEAN NOT NULL,
    factors       TEXT NOT NULL,
    recorded_by   UUID,
    recorded_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_risk_assessments_client ON acc_risk_assessments (tenant_id, client_id, recorded_at DESC);

CREATE OR REPLACE FUNCTION acc_risk_assessments_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'A recorded risk assessment cannot be changed or deleted. Record a new one instead.';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_acc_risk_assessments_immutable ON acc_risk_assessments;
CREATE TRIGGER trg_acc_risk_assessments_immutable BEFORE UPDATE OR DELETE ON acc_risk_assessments
    FOR EACH ROW EXECUTE FUNCTION acc_risk_assessments_immutable();
