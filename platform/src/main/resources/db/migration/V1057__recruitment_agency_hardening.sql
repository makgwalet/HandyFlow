-- Recruitment Agency hardening (audit 2026-12-02, findings F1, F3, F4, F6, F9).
--
-- 1. Recruitment-specific permissions to replace the generic USER_* checks the agency endpoints used.
-- 2. Row versions so two people saving the same record at once no longer overwrite each other.
-- 3. The fee percentage actually applied is kept on the placement.
-- 4. An idempotency key on payments so a repeated click or retry records one payment.
-- 5. A trail of who opened or replaced a candidate's CV.

-- 1. Permissions ---------------------------------------------------------------------------------------------------------

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by) VALUES
 (gen_random_uuid(), 'RECRUITMENTAGENCY_CANDIDATE_READ',   'Search and view the agency''s candidate pool',                                  true,  'recruitmentagency', 'CANDIDATE', 'READ',   'SENSITIVE', false, 'ADMIN'),
 (gen_random_uuid(), 'RECRUITMENTAGENCY_CV',               'Open and replace candidates'' CVs',                                              false, 'recruitmentagency', NULL,        'CV',     'SENSITIVE', false, 'ADMIN'),
 (gen_random_uuid(), 'RECRUITMENTAGENCY_PLACEMENT_MANAGE', 'Submit candidates, move them through the pipeline, place them and record guarantee failures', false, 'recruitmentagency', 'PLACEMENT', 'MANAGE', 'SENSITIVE', false, 'ADMIN'),
 (gen_random_uuid(), 'RECRUITMENTAGENCY_BILLING_MANAGE',   'Create and send placement invoices and record payments',                        false, 'recruitmentagency', 'BILLING',   'MANAGE', 'FINANCIAL', false, 'ADMIN'),
 (gen_random_uuid(), 'RECRUITMENTAGENCY_AUDIT',            'See who opened or replaced candidates'' CVs',                                    true,  'recruitmentagency', NULL,        'AUDIT',  'SENSITIVE', false, 'ADMIN')
ON CONFLICT (name) DO NOTHING;

-- Who gets what. These go only to roles that already hold a RECRUITMENTAGENCY_* permission, so the people the module was meant for keep
-- working. A role that reached these actions only through a generic USER_* permission no longer can: that was the gap.
--   candidate read: READ, MANAGE, ADMIN      CV: MANAGE, ADMIN      placements and billing: MANAGE, ADMIN      audit: ADMIN
INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
FROM role_permissions rp
JOIN permissions src ON src.id = rp.permission_id
JOIN (VALUES
    ('RECRUITMENTAGENCY_READ',   'RECRUITMENTAGENCY_CANDIDATE_READ'),
    ('RECRUITMENTAGENCY_MANAGE', 'RECRUITMENTAGENCY_CANDIDATE_READ'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_CANDIDATE_READ'),
    ('RECRUITMENTAGENCY_MANAGE', 'RECRUITMENTAGENCY_CV'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_CV'),
    ('RECRUITMENTAGENCY_MANAGE', 'RECRUITMENTAGENCY_PLACEMENT_MANAGE'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_PLACEMENT_MANAGE'),
    ('RECRUITMENTAGENCY_MANAGE', 'RECRUITMENTAGENCY_BILLING_MANAGE'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_BILLING_MANAGE'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_AUDIT')
) AS m(old_name, new_name) ON m.old_name = src.name
JOIN permissions np ON np.name = m.new_name
WHERE NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = np.id);

-- Starting-role definitions for companies registered from now on follow the same rule.
INSERT INTO role_template_permissions (template_key, permission_name)
SELECT DISTINCT t.template_key, m.new_name
FROM role_template_permissions t
JOIN (VALUES
    ('RECRUITMENTAGENCY_READ',   'RECRUITMENTAGENCY_CANDIDATE_READ'),
    ('RECRUITMENTAGENCY_MANAGE', 'RECRUITMENTAGENCY_CANDIDATE_READ'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_CANDIDATE_READ'),
    ('RECRUITMENTAGENCY_MANAGE', 'RECRUITMENTAGENCY_CV'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_CV'),
    ('RECRUITMENTAGENCY_MANAGE', 'RECRUITMENTAGENCY_PLACEMENT_MANAGE'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_PLACEMENT_MANAGE'),
    ('RECRUITMENTAGENCY_MANAGE', 'RECRUITMENTAGENCY_BILLING_MANAGE'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_BILLING_MANAGE'),
    ('RECRUITMENTAGENCY_ADMIN',  'RECRUITMENTAGENCY_AUDIT')
) AS m(old_name, new_name) ON m.old_name = t.permission_name
ON CONFLICT DO NOTHING;

-- 2. Row versions --------------------------------------------------------------------------------------------------------
-- reca_agency_clients already has one.

ALTER TABLE reca_requisitions ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE reca_candidates   ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE reca_placements   ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE reca_invoices     ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- 3. Fee percentage applied at placement. Placements made before this patch have none recorded (the amount and a history note
--    are all that exist), so the column stays empty for them.

ALTER TABLE reca_placements ADD COLUMN placement_fee_pct NUMERIC(5,2);

-- 4. Payment idempotency. Several payments with no key are fine; the same key twice in one company is not.

ALTER TABLE reca_payments ADD COLUMN idempotency_key VARCHAR(100);
CREATE UNIQUE INDEX uq_reca_payments_idempotency ON reca_payments (tenant_id, idempotency_key) WHERE idempotency_key IS NOT NULL;

-- 5. CV access trail.

CREATE TABLE reca_cv_access_log (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL,
    candidate_id UUID         NOT NULL REFERENCES reca_candidates(id),
    action       VARCHAR(20)  NOT NULL CHECK (action IN ('DOWNLOADED', 'UPLOADED')),
    user_id      UUID,
    user_name    VARCHAR(255),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_reca_cv_access_candidate ON reca_cv_access_log (tenant_id, candidate_id, created_at DESC);
