-- V1026: tender approvals (audit decision 3 of 2026-12-01). Confirm the next free Flyway version before applying.
--
-- One row per decision. Rows are never edited except to say they no longer apply (INVALIDATED) or were replaced (SUPERSEDED), so the table is
-- the approval history. subject_version is a fingerprint of exactly what was approved (the pricing, the technical response, or the built package);
-- an approval is current only while today's fingerprint still equals it. The final approval also records the package (id and SHA-256) and the
-- pricing and technical approvals it rests on.
CREATE TABLE tender_approvals (
    id                    UUID PRIMARY KEY,
    tenant_id             UUID NOT NULL,
    tender_id             UUID NOT NULL REFERENCES tenders(id),
    stage                 VARCHAR(30) NOT NULL,
    status                VARCHAR(20) NOT NULL,
    subject_version       VARCHAR(64),
    package_id            UUID REFERENCES tender_packages(id),
    package_sha256        VARCHAR(64),
    pricing_approval_id   UUID REFERENCES tender_approvals(id),
    technical_approval_id UUID REFERENCES tender_approvals(id),
    note                  TEXT,
    decided_by            UUID NOT NULL,
    decided_at            TIMESTAMPTZ NOT NULL,
    invalidated_at        TIMESTAMPTZ,
    invalidated_reason    TEXT,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version               BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_tender_approvals_stage  CHECK (stage IN ('PRICING', 'TECHNICAL_REVIEW', 'FINAL_PACKAGE')),
    CONSTRAINT ck_tender_approvals_status CHECK (status IN ('APPROVED', 'REJECTED', 'INVALIDATED', 'SUPERSEDED'))
);
CREATE INDEX idx_tender_approvals_tender ON tender_approvals (tenant_id, tender_id, decided_at DESC);

-- Whether this tender needs the approvals before it can be submitted. New tenders do. Tenders that already exist keep working as they did until an
-- administrator switches approvals on for them (the change is audited with a reason).
ALTER TABLE tenders ADD COLUMN approvals_required BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE tenders SET approvals_required = FALSE;

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'COMPLIANCE_PRICING_APPROVE',   'Approve a tender''s pricing (Commercial Manager); cannot approve pricing you prepared'),
    (gen_random_uuid(), 'COMPLIANCE_TECHNICAL_REVIEW',  'Review a tender''s technical response (Independent Reviewer); cannot review work you prepared'),
    (gen_random_uuid(), 'COMPLIANCE_PACKAGE_APPROVE',   'Give the final approval of a tender submission package (Authorised Final Approver); cannot approve a package you built')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('COMPLIANCE_PRICING_APPROVE',  'compliancetender', 'pricing',   'APPROVE', 'FINANCIAL', true, 'ADMIN'),
    ('COMPLIANCE_TECHNICAL_REVIEW', 'compliancetender', 'technical', 'REVIEW',  'SENSITIVE', true, 'ADMIN'),
    ('COMPLIANCE_PACKAGE_APPROVE',  'compliancetender', 'package',   'APPROVE', 'SENSITIVE', true, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.name = 'ADMIN'
  AND p.name IN ('COMPLIANCE_PRICING_APPROVE', 'COMPLIANCE_TECHNICAL_REVIEW', 'COMPLIANCE_PACKAGE_APPROVE')
  AND NOT EXISTS (SELECT 1 FROM role_permissions rp WHERE rp.role_id = r.id AND rp.permission_id = p.id);
