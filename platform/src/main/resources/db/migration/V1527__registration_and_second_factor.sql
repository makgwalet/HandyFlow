-- Registration and the four journeys (audit tab 2): size band and setup checklist, versions of the legal documents, marketing consent by
-- channel, people import, and a second factor at sign-in. Everything here is new; nothing existing is changed or removed, except that people
-- who joined through an emailed invitation are marked as having a verified address, because the link proved it.
--
-- Rollback (run it before starting an older version; it deletes what was recorded in these tables):
--   DROP TABLE people_import_rows, people_import_jobs, mfa_challenges, user_mfa_recovery_codes, user_mfa, marketing_consents, legal_acceptances,
--              legal_documents, onboarding_items, business_type_modules, business_types;
--   DROP FUNCTION legal_documents_are_kept();
--   ALTER TABLE tenants DROP COLUMN size_band, DROP COLUMN email_check_from;
--   ALTER TABLE permissions DROP COLUMN needs_second_factor;
--   DELETE FROM usage_limits WHERE metric = 'IMPORT_ROWS';
--   DELETE FROM permissions WHERE name = 'ONBOARDING_MANAGE';
--   UPDATE users u SET email_verified = FALSE, email_verified_at = NULL FROM users_verified_by_v1527 v WHERE v.id = u.id;
--   DROP TABLE users_verified_by_v1527;
--   DELETE FROM flyway_schema_history WHERE version = '1527';

-- ── The company ─────────────────────────────────────────────────────────────────────────────────────────────────────
ALTER TABLE tenants
    ADD COLUMN size_band        VARCHAR(10) CONSTRAINT chk_tenants_size_band CHECK (size_band IN ('1', '2-10', '11-50', '51-250', '250+')),
    ADD COLUMN email_check_from TIMESTAMPTZ;
COMMENT ON COLUMN tenants.size_band IS 'Answer to "How many people work here?". Empty for companies from before V1527: they have no setup checklist';
COMMENT ON COLUMN tenants.email_check_from IS 'From when an unverified address may not invite, send customer documents or pay. Empty: always. Set for companies from before V1527';
-- Owner, 26 December 2026: existing companies get 14 days.
UPDATE tenants SET email_check_from = now() + interval '14 days';

CREATE TABLE users_verified_by_v1527 AS
    SELECT u.id FROM users u WHERE NOT u.email_verified
       AND EXISTS (SELECT 1 FROM user_invitations i WHERE i.tenant_id = u.tenant_id AND lower(i.email) = lower(u.email) AND i.status = 'ACCEPTED');
UPDATE users u SET email_verified = TRUE, email_verified_at = now() FROM users_verified_by_v1527 v WHERE v.id = u.id;

CREATE TABLE business_types (
    code       VARCHAR(50) PRIMARY KEY,
    label      VARCHAR(80) NOT NULL,
    sort_order INTEGER     NOT NULL
);
CREATE TABLE business_type_modules (
    business_type VARCHAR(50) NOT NULL REFERENCES business_types (code) ON DELETE CASCADE,
    module_key    VARCHAR(50) NOT NULL,
    sort_order    INTEGER     NOT NULL,
    PRIMARY KEY (business_type, module_key)
);
COMMENT ON TABLE business_type_modules IS 'Suggested at sign-up, never ticked beforehand';

INSERT INTO business_types (code, label, sort_order) VALUES
    ('FUEL', 'Fuel station or depot', 1), ('RETAIL', 'Shop or wholesale', 2), ('CLINIC', 'Clinic or practice', 3), ('SECURITY', 'Security company', 4),
    ('CONSTRUCTION', 'Construction or earthmoving', 5), ('TRANSPORT', 'Transport or logistics', 6), ('FARMING', 'Farming', 7), ('PROPERTY', 'Property letting', 8),
    ('EVENTS', 'Events and venues', 9), ('APPOINTMENTS', 'Salon, repairs or other appointments', 10), ('FACILITIES', 'Cleaning or facilities services', 11),
    ('ACCOUNTING', 'Accounting, bookkeeping or payroll firm', 12), ('LEGAL', 'Law firm', 13), ('RECRUITMENT', 'Recruitment agency', 14), ('TRAINING', 'Training provider', 15),
    ('CREATIVE', 'Design, print or marketing', 16), ('INSURANCE', 'Insurance brokerage', 17), ('OTHER', 'Something else', 99);

INSERT INTO business_type_modules (business_type, module_key, sort_order)
SELECT v.* FROM (VALUES
    ('FUEL', 'fuel', 1), ('FUEL', 'fleet', 2), ('FUEL', 'pos', 3), ('RETAIL', 'pos', 1), ('RETAIL', 'warehousing', 2), ('RETAIL', 'supply_chain', 3), ('CLINIC', 'clinic', 1), ('CLINIC', 'hr', 2),
    ('SECURITY', 'security', 1), ('SECURITY', 'hr', 2), ('SECURITY', 'fleet', 3), ('CONSTRUCTION', 'earthmoving', 1), ('CONSTRUCTION', 'contracting', 2), ('CONSTRUCTION', 'fleet', 3),
    ('TRANSPORT', 'fleet', 1), ('TRANSPORT', 'warehousing', 2), ('TRANSPORT', 'hr', 3), ('FARMING', 'agriculture', 1), ('FARMING', 'fleet', 2), ('FARMING', 'hr', 3), ('PROPERTY', 'property', 1), ('PROPERTY', 'accounting', 2),
    ('EVENTS', 'events', 1), ('EVENTS', 'bookings', 2), ('APPOINTMENTS', 'bookings', 1), ('APPOINTMENTS', 'pos', 2), ('FACILITIES', 'facilitiesmanagement', 1), ('FACILITIES', 'hr', 2),
    ('ACCOUNTING', 'accountant', 1), ('ACCOUNTING', 'bookkeeping', 2), ('ACCOUNTING', 'payrollbureau', 3), ('LEGAL', 'legalpractice', 1), ('LEGAL', 'accounting', 2), ('RECRUITMENT', 'recruitmentagency', 1),
    ('TRAINING', 'trainingprovider', 1), ('CREATIVE', 'creative', 1), ('CREATIVE', 'tasks', 2), ('INSURANCE', 'insurancebrokerage', 1), ('INSURANCE', 'accounting', 2),
    ('OTHER', 'accounting', 1), ('OTHER', 'hr', 2), ('OTHER', 'tasks', 3)
) AS v (business_type, module_key, sort_order) WHERE EXISTS (SELECT 1 FROM module_catalogue c WHERE c.key = v.module_key);

-- ── Setup checklist ─────────────────────────────────────────────────────────────────────────────────────────────────
CREATE TABLE onboarding_items (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    item_key    VARCHAR(80) NOT NULL,
    module_key  VARCHAR(50),
    requirement VARCHAR(10) NOT NULL CHECK (requirement IN ('MUST', 'OFFERED')),
    state       VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'DONE', 'SKIPPED')),
    state_by    UUID        REFERENCES users (id) ON DELETE SET NULL,
    state_at    TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_onboarding_items UNIQUE (tenant_id, item_key)
);
COMMENT ON COLUMN onboarding_items.state_by IS 'Who ticked or skipped it; empty when HandyFlow saw that it was done';

INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by) VALUES
    (gen_random_uuid(), 'ONBOARDING_MANAGE', 'Tick off, skip and reopen steps of the company setup checklist', FALSE, 'core', 'onboarding', 'MANAGE', 'NORMAL', FALSE, 'ADMIN');
INSERT INTO role_permissions (role_id, permission_id)
    SELECT r.id, p.id FROM roles r CROSS JOIN permissions p WHERE r.name = 'ADMIN' AND p.name = 'ONBOARDING_MANAGE' ON CONFLICT DO NOTHING;

-- ── Legal documents ─────────────────────────────────────────────────────────────────────────────────────────────────
CREATE TABLE legal_documents (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    doc_type     VARCHAR(10)  NOT NULL CHECK (doc_type IN ('TERMS', 'PRIVACY')),
    version      INTEGER      NOT NULL CHECK (version >= 0),
    title        VARCHAR(120) NOT NULL,
    body         TEXT         NOT NULL,
    placeholder  BOOLEAN      NOT NULL DEFAULT FALSE,
    published_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_by UUID,
    CONSTRAINT uq_legal_documents UNIQUE (doc_type, version)
);
COMMENT ON TABLE legal_documents IS 'A published version is never changed; a correction is a new version. The newest version of a type is the current one';
COMMENT ON COLUMN legal_documents.placeholder IS 'TRUE: not a legal text. It is recorded at sign-up, and everyone is asked to accept the first real version';

CREATE FUNCTION legal_documents_are_kept() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'A published legal document cannot be changed or removed; publish a new version';
END $$;
CREATE TRIGGER trg_legal_documents_are_kept BEFORE UPDATE OR DELETE ON legal_documents FOR EACH ROW EXECUTE FUNCTION legal_documents_are_kept();

INSERT INTO legal_documents (doc_type, version, title, body, placeholder) VALUES
    ('TERMS', 0, 'Terms of Service', 'This document is not final. HandyFlow has not published its terms yet. When it does, you will be asked to read and accept them.', TRUE),
    ('PRIVACY', 0, 'Privacy Policy', 'This document is not final. HandyFlow has not published its privacy policy yet. When it does, you will be asked to read and accept it.', TRUE);

CREATE TABLE legal_acceptances (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    document_id UUID        NOT NULL REFERENCES legal_documents (id),
    doc_type    VARCHAR(10) NOT NULL,
    version     INTEGER     NOT NULL,
    accepted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    source      VARCHAR(12) NOT NULL CHECK (source IN ('REGISTRATION', 'INVITATION', 'PROMPT')),
    ip_address  VARCHAR(64),
    CONSTRAINT uq_legal_acceptances UNIQUE (user_id, document_id)
);
CREATE INDEX idx_legal_acceptances_tenant ON legal_acceptances (tenant_id, user_id);

CREATE TABLE marketing_consents (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    channel     VARCHAR(10)  NOT NULL CHECK (channel IN ('EMAIL', 'SMS', 'WHATSAPP')),
    granted     BOOLEAN      NOT NULL,
    wording     VARCHAR(300) NOT NULL,
    source      VARCHAR(12)  NOT NULL CHECK (source IN ('REGISTRATION', 'PROFILE')),
    recorded_at TIMESTAMPTZ  NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX idx_marketing_consents_user ON marketing_consents (user_id, channel, recorded_at DESC);
COMMENT ON TABLE marketing_consents IS 'News from HandyFlow itself, separate from the terms. One row for each answer; the newest per channel counts. No row: no consent';

-- ── Second factor ───────────────────────────────────────────────────────────────────────────────────────────────────
ALTER TABLE permissions ADD COLUMN needs_second_factor BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN permissions.needs_second_factor IS 'Whoever holds it must sign in with an authenticator app after the grace period: managing access, and paying, approving or posting money';
UPDATE permissions SET needs_second_factor = TRUE WHERE name IN (
    'ROLE_MANAGE', 'USER_UPDATE', 'USER_DEACTIVATE', 'SETTINGS_MANAGE', 'APPROVALS_MANAGE', 'BILLING_MANAGE', 'PLATFORM_API_KEYS_MANAGE', 'PLATFORM_API_KEYS_APPROVE', 'PAYMENT_EVENTS_MANAGE', 'PAYMENT_EVENTS_APPROVE', 'PAYMENT_EVENTS_APPLY',
    'AP_MANAGE', 'AP_APPROVE', 'AP_PAY', 'AP_SUPPLIER_BANKING', 'ACCOUNTING_ADMIN', 'ACCOUNTING_MANAGE', 'ACCOUNTING_PERIOD_REOPEN', 'ACCOUNTING_RECON_SIGNOFF', 'INVOICE_APPROVE', 'INVOICE_REFUND', 'CREDIT_NOTE_APPROVE',
    'EXPENSES_ADMIN', 'EXPENSES_MANAGE', 'HR_COMPENSATION_APPROVE', 'HR_COMPENSATION_MANAGE', 'PAYROLL_APPROVE', 'PAYROLL_BANK_FILE_GENERATE', 'PAYROLL_CONFIGURATION_ADMIN', 'PAYROLL_FINALISE', 'PAYROLL_PREPARE', 'PAYROLL_RUN', 'PAYROLL_STATUTORY_EXPORT',
    'PAYROLLBUREAU_ADMIN', 'PAYROLLBUREAU_APPROVE', 'PAYROLLBUREAU_MANAGE', 'SECURITY_PAYROLL_MANAGE', 'SECURITY_PAYROLL_APPROVE', 'SECURITY_PAYROLL_PAY', 'SECURITY_GUARD_BANKING_MANAGE', 'SECURITY_BILLING_MANAGE',
    'ACCOUNTANT_JOURNAL_POST', 'ACCOUNTANT_BILLING_WRITE', 'ACCOUNTANT_PAYMENT_RECORD', 'ACCOUNTANT_PERIOD_CLOSE', 'ACCOUNTANT_FEE_WRITEOFF', 'BOOKKEEPING_JOURNAL_POST', 'BOOKINGAGENCY_BILLING', 'CREATIVE_FINANCE', 'PROPERTY_FINANCE', 'PROPERTY_APPROVE',
    'INSURANCE_PREMIUM_MANAGE', 'INSURANCE_CLAIM_SETTLE_APPROVE', 'SCM_INVOICE', 'SCM_SUPPLIER_BANK_VERIFY', 'SCM_PO_APPROVE', 'FUEL_SUPPLIER_INVOICE_MANAGE', 'FUEL_SUPPLIER_BANK_EDIT', 'FUEL_SUPPLIER_BANK_VERIFY', 'EVENTS_REFUND', 'EVENTS_BUDGET_APPROVE',
    'LEGALPRACTICE_TRUST_RECEIVE', 'LEGALPRACTICE_TRUST_PAYMENT_REQUEST', 'LEGALPRACTICE_TRUST_PAYMENT_APPROVE', 'LEGALPRACTICE_TRUST_RECONCILE', 'LEGALPRACTICE_TRUST_RECONCILE_APPROVE', 'COMPLIANCE_SERVICES_BILLING_MANAGE',
    'FACILITIESMANAGEMENT_BILLING_APPROVE', 'FACILITIESMANAGEMENT_BILLING_MANAGE', 'WAREHOUSING_BILLING_APPROVE', 'WAREHOUSING_BILLING_PREPARE', 'RECRUITMENTAGENCY_BILLING_MANAGE', 'CLINIC_PAYMENT_REVERSE', 'CLINIC_CREDIT_NOTE_APPROVE', 'CLINIC_WRITE_OFF');

CREATE TABLE user_mfa (
    user_id          UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    tenant_id        UUID NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    grace_started_at TIMESTAMPTZ,
    pending_secret   TEXT,
    secret           TEXT,
    confirmed_at     TIMESTAMPTZ,
    last_step        BIGINT  NOT NULL DEFAULT 0,
    failed_count     INTEGER NOT NULL DEFAULT 0,
    locked_until     TIMESTAMPTZ,
    CONSTRAINT chk_user_mfa_on CHECK ((secret IS NULL) = (confirmed_at IS NULL))
);
COMMENT ON COLUMN user_mfa.secret IS 'Encrypted with app.security.encryption.key. Present only when the second factor is on';
COMMENT ON COLUMN user_mfa.last_step IS 'The 30-second step of the last code that was accepted, so that no code works twice';
COMMENT ON COLUMN user_mfa.grace_started_at IS 'First sign-in with a right that needs a second factor';

CREATE TABLE user_mfa_recovery_codes (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id   UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code_hash VARCHAR(64) NOT NULL,
    used_at   TIMESTAMPTZ,
    CONSTRAINT uq_user_mfa_recovery_codes UNIQUE (user_id, code_hash)
);

CREATE TABLE mfa_challenges (
    token_hash VARCHAR(64) PRIMARY KEY,
    tenant_id  UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind       VARCHAR(5)  NOT NULL CHECK (kind IN ('CODE', 'SETUP')),
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ
);
CREATE INDEX idx_mfa_challenges_expires ON mfa_challenges (expires_at);
COMMENT ON TABLE mfa_challenges IS 'Between the right password and the right code. Not a session: it opens nothing else';

-- ── People import ───────────────────────────────────────────────────────────────────────────────────────────────────
CREATE TABLE people_import_jobs (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    created_by   UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    file_name    VARCHAR(255) NOT NULL,
    status       VARCHAR(10)  NOT NULL CHECK (status IN ('CHECKED', 'QUEUED', 'RUNNING', 'DONE', 'STOPPED')),
    note         VARCHAR(500),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    started_at   TIMESTAMPTZ,
    finished_at  TIMESTAMPTZ
);
CREATE INDEX idx_people_import_jobs_tenant ON people_import_jobs (tenant_id, created_at DESC);
CREATE INDEX idx_people_import_jobs_open ON people_import_jobs (started_at) WHERE status IN ('QUEUED', 'RUNNING');

CREATE TABLE people_import_rows (
    job_id     UUID         NOT NULL REFERENCES people_import_jobs (id) ON DELETE CASCADE,
    row_no     INTEGER      NOT NULL,
    email      VARCHAR(255) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name  VARCHAR(100) NOT NULL,
    job_title  VARCHAR(100),
    department VARCHAR(100),
    role_name  VARCHAR(100),
    role_id    UUID,
    status     VARCHAR(10)  NOT NULL CHECK (status IN ('ERROR', 'READY', 'INVITED', 'FAILED')),
    problem    VARCHAR(500),
    PRIMARY KEY (job_id, row_no)
);
COMMENT ON COLUMN people_import_rows.row_no IS 'Line in the file as a spreadsheet numbers it: the headings are line 1';

-- Most rows in one file, by plan (owner, 26 December 2026). The seats of the plan apply as well.
INSERT INTO usage_limits (tier, metric, limit_value, provisional, version, effective_from, approved_by, approved_on) VALUES
    ('STARTER', 'IMPORT_ROWS', 50, FALSE, 1, DATE '2026-12-26', 'Owner', DATE '2026-12-26'), ('GROWTH', 'IMPORT_ROWS', 250, FALSE, 1, DATE '2026-12-26', 'Owner', DATE '2026-12-26'),
    ('BUSINESS', 'IMPORT_ROWS', 1000, FALSE, 1, DATE '2026-12-26', 'Owner', DATE '2026-12-26'), ('ENTERPRISE', 'IMPORT_ROWS', 5000, FALSE, 1, DATE '2026-12-26', 'Owner', DATE '2026-12-26');
