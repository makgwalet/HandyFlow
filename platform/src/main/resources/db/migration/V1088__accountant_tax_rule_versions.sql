-- V1088: versioned tax rules with an approval trail.
--
-- The deadline rules (and later the VAT invoice rules) must be confirmed by a named tax practitioner before the
-- practice relies on them. A rule set is proposed (DRAFT), submitted, then APPROVED or REJECTED by a different person
-- who records the reviewer's name and registration number, the approval date and the SARS or legislative reference.
-- An approved set is never edited: a change is a new version with its own effective date. Until a set is approved the
-- practice is in the state TAX_RULES_PENDING_APPROVAL.
--
-- Two new permissions, held by nobody until a role is given them (V1084 gave partner-only permissions to roles
-- holding ACCOUNTANT_SIGNOFF; these do the same, so existing partners can propose and approve). Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ACCOUNTANT_TAX_RULES_MANAGE',  'Propose and submit a new version of the practice''s tax rules'),
    (gen_random_uuid(), 'ACCOUNTANT_TAX_RULES_APPROVE', 'Approve or reject a submitted tax rule version, recording the reviewing practitioner')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key,
       resource = v.resource,
       verb = v.verb,
       sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person,
       grantable_by = v.grantable_by
  FROM (VALUES
    ('ACCOUNTANT_TAX_RULES_MANAGE',  'accountant', 'tax_rules', 'MANAGE',  'SENSITIVE', false, 'ADMIN'),
    ('ACCOUNTANT_TAX_RULES_APPROVE', 'accountant', 'tax_rules', 'APPROVE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_SIGNOFF'
  JOIN permissions np ON np.name IN ('ACCOUNTANT_TAX_RULES_MANAGE', 'ACCOUNTANT_TAX_RULES_APPROVE')
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS acc_tax_rule_sets (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id               UUID NOT NULL,
    rule_key                VARCHAR(30) NOT NULL CHECK (rule_key IN ('DEADLINES', 'VAT_INVOICE')),
    version                 INTEGER NOT NULL,
    status                  VARCHAR(12) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED', 'RETIRED')),
    effective_from          DATE NOT NULL,
    summary                 VARCHAR(300) NOT NULL,
    content                 TEXT NOT NULL,
    created_by              UUID,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    submitted_at            TIMESTAMPTZ,
    reviewer_name           VARCHAR(150),
    reviewer_registration   VARCHAR(80),
    legislative_reference   VARCHAR(300),
    approved_on             DATE,
    decided_by              UUID,
    decided_at              TIMESTAMPTZ,
    reject_reason           VARCHAR(500),
    UNIQUE (tenant_id, rule_key, version)
);
CREATE INDEX IF NOT EXISTS idx_acc_tax_rule_sets_key ON acc_tax_rule_sets (tenant_id, rule_key, status, effective_from);

CREATE TABLE IF NOT EXISTS acc_tax_rule_events (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL,
    rule_set_id UUID NOT NULL REFERENCES acc_tax_rule_sets (id) ON DELETE CASCADE,
    action      VARCHAR(12) NOT NULL,
    note        VARCHAR(500),
    acted_by    UUID,
    acted_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_tax_rule_events_set ON acc_tax_rule_events (rule_set_id, acted_at);
