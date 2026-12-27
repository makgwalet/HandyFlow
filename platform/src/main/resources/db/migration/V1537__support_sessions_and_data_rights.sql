-- V1537: HandyFlow's own administration and the data rights of a company (audit tab 9).
--
--   * Support and emergency sessions keep using admin_impersonation_sessions, so the old ones stay in the same log.
--   * A price needs a second person; staff roles COMMERCIAL and SECURITY.
--   * Company export, closure with a 30-day wait, retention schedule, breach register, AI switches and AI call log.
--   * Nothing here deletes or changes a customer's record. Every retention rule starts as a dry run and has no confirmed period.
--
-- ROLLBACK (loses what was recorded in the new tables; put the application back first):
--   DROP TABLE ai_call_log, ai_feature_settings, privacy_breach_companies, privacy_breach_steps, privacy_breaches, retention_runs, retention_rules, company_closures,
--              company_export_parts, company_exports, module_price_proposals, support_data_permissions, support_session_views;
--   ALTER TABLE module_tier_prices DROP CONSTRAINT ck_tier_price_two_people;
--   DELETE FROM admin_impersonation_sessions WHERE state IN ('ASKED', 'REFUSED');
--   ALTER TABLE admin_impersonation_sessions DROP COLUMN kind, DROP COLUMN state, DROP COLUMN ticket, DROP COLUMN modules, DROP COLUMN shows, DROP COLUMN minutes, DROP COLUMN admin_name, DROP COLUMN asked_at,
--              DROP COLUMN expires_at, DROP COLUMN ended_by, DROP COLUMN approved_by, DROP COLUMN approved_email, DROP COLUMN approved_at, DROP COLUMN refused_reason, DROP COLUMN code_hash, DROP COLUMN code_until,
--              DROP COLUMN told_at, DROP COLUMN told_to, DROP COLUMN tell_problem, DROP COLUMN review_due, DROP COLUMN reviewed_by, DROP COLUMN reviewed_email, DROP COLUMN reviewed_at, DROP COLUMN review_notes;
--   UPDATE admin_users SET active = FALSE, role = 'READ_ONLY' WHERE role IN ('COMMERCIAL', 'SECURITY');
--   ALTER TABLE admin_users DROP CONSTRAINT admin_users_role_check, ADD CONSTRAINT admin_users_role_check CHECK (role IN ('SUPERADMIN', 'SUPPORT', 'FINANCE', 'READ_ONLY'));
--   DELETE FROM role_permissions WHERE permission_id IN (SELECT id FROM permissions WHERE name = 'PRIVACY_MANAGE');
--   DELETE FROM permissions WHERE name = 'PRIVACY_MANAGE';
--   DELETE FROM hf_rls_tables WHERE table_name IN ('support_session_views', 'support_data_permissions', 'company_exports', 'company_export_parts', 'company_closures', 'privacy_breach_companies', 'ai_feature_settings', 'ai_call_log');
--   DELETE FROM flyway_schema_history WHERE version = '1537';

-- ── Support and emergency sessions ────────────────────────────────────────────────────────────────────────────────

ALTER TABLE admin_impersonation_sessions
    ADD COLUMN kind           VARCHAR(10)  NOT NULL DEFAULT 'SUPPORT',
    ADD COLUMN state          VARCHAR(10)  NOT NULL DEFAULT 'OPEN',
    ADD COLUMN ticket         VARCHAR(60),
    ADD COLUMN modules        TEXT[]       NOT NULL DEFAULT '{}',
    ADD COLUMN shows          TEXT[]       NOT NULL DEFAULT '{}',   -- emergency only: the sensitive kinds that two people agreed to open
    ADD COLUMN minutes        INTEGER      NOT NULL DEFAULT 15,
    ADD COLUMN admin_name     VARCHAR(255),
    ADD COLUMN asked_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    ADD COLUMN expires_at     TIMESTAMPTZ,
    ADD COLUMN ended_by       VARCHAR(255),
    ADD COLUMN approved_by    UUID,
    ADD COLUMN approved_email VARCHAR(255),
    ADD COLUMN approved_at    TIMESTAMPTZ,
    ADD COLUMN refused_reason VARCHAR(500),
    ADD COLUMN code_hash      VARCHAR(64),                          -- the one-time code that opens the view, 60 seconds
    ADD COLUMN code_until     TIMESTAMPTZ,
    ADD COLUMN told_at        TIMESTAMPTZ,                          -- when the owner's email was handed to the mail server
    ADD COLUMN told_to        INTEGER      NOT NULL DEFAULT 0,
    ADD COLUMN tell_problem   VARCHAR(300),
    ADD COLUMN review_due     DATE,
    ADD COLUMN reviewed_by    UUID,
    ADD COLUMN reviewed_email VARCHAR(255),
    ADD COLUMN reviewed_at    TIMESTAMPTZ,
    ADD COLUMN review_notes   TEXT;

-- Sessions from before: 15 minutes, no ticket, and nobody was told. They are shown to the customer as they were.
UPDATE admin_impersonation_sessions SET state = 'ENDED', asked_at = started_at, expires_at = started_at + interval '15 minutes', told_at = now(), tell_problem = 'Opened before HandyFlow told customers about sessions';

ALTER TABLE admin_impersonation_sessions
    ADD CONSTRAINT ck_support_kind CHECK (kind IN ('SUPPORT', 'EMERGENCY')),
    ADD CONSTRAINT ck_support_state CHECK (state IN ('ASKED', 'OPEN', 'REFUSED', 'ENDED')),
    ADD CONSTRAINT ck_support_minutes CHECK (minutes BETWEEN 5 AND 60),
    ADD CONSTRAINT ck_support_ticket CHECK (kind = 'EMERGENCY' OR state = 'ENDED' OR (ticket IS NOT NULL AND cardinality(modules) > 0)),
    ADD CONSTRAINT ck_support_shows CHECK (shows <@ ARRAY['HEALTH', 'PAYROLL', 'IDENTITY'] AND (kind = 'EMERGENCY' OR cardinality(shows) = 0)),
    ADD CONSTRAINT ck_support_two_people CHECK ((approved_by IS NULL OR approved_by <> admin_user_id) AND (kind <> 'EMERGENCY' OR state IN ('ASKED', 'REFUSED') OR approved_by IS NOT NULL)),
    ADD CONSTRAINT ck_support_review_by_another CHECK (reviewed_by IS NULL OR reviewed_by <> admin_user_id);

CREATE INDEX idx_support_sessions_tenant ON admin_impersonation_sessions (tenant_id, asked_at DESC);
CREATE INDEX idx_support_sessions_open ON admin_impersonation_sessions (state, expires_at) WHERE state IN ('ASKED', 'OPEN');
CREATE INDEX idx_support_sessions_untold ON admin_impersonation_sessions (asked_at) WHERE told_at IS NULL;

-- What was opened in a session: the address without its query, once, with a count.
CREATE TABLE support_session_views (
    session_id UUID         NOT NULL REFERENCES admin_impersonation_sessions (id) ON DELETE CASCADE,
    tenant_id  UUID         NOT NULL REFERENCES tenants (id),
    path       VARCHAR(300) NOT NULL,
    module     VARCHAR(50)  NOT NULL,
    refused    VARCHAR(40)  NOT NULL DEFAULT '',        -- why it stayed closed; empty = shown
    times      INTEGER      NOT NULL DEFAULT 1,
    first_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (session_id, path, refused)
);

-- The customer lets support see a sensitive kind until a moment of their choice.
CREATE TABLE support_data_permissions (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID         NOT NULL REFERENCES tenants (id),
    shows        VARCHAR(10)  NOT NULL CHECK (shows IN ('HEALTH', 'PAYROLL', 'IDENTITY')),
    until_at     TIMESTAMPTZ  NOT NULL,
    allowed_by   UUID         NOT NULL,
    allowed_name VARCHAR(255),
    allowed_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    withdrawn_at TIMESTAMPTZ,
    withdrawn_by UUID,
    CHECK (until_at <= allowed_at + interval '7 days')
);
CREATE INDEX idx_support_data_permissions ON support_data_permissions (tenant_id, until_at DESC);

-- ── Prices need a second person ───────────────────────────────────────────────────────────────────────────────────

ALTER TABLE admin_users DROP CONSTRAINT admin_users_role_check;
ALTER TABLE admin_users ADD CONSTRAINT admin_users_role_check CHECK (role IN ('SUPERADMIN', 'SUPPORT', 'FINANCE', 'COMMERCIAL', 'SECURITY', 'READ_ONLY'));

-- NOT VALID: prices that one person proposed and approved before today stay as they are.
ALTER TABLE module_tier_prices ADD CONSTRAINT ck_tier_price_two_people CHECK (approved_by IS NULL OR created_by IS NULL OR approved_by <> created_by) NOT VALID;

CREATE TABLE module_price_proposals (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    module_key     VARCHAR(50)   NOT NULL,
    old_price      NUMERIC(12, 2),
    new_price      NUMERIC(12, 2) NOT NULL CHECK (new_price >= 0),
    note           VARCHAR(300),
    proposed_by    UUID          NOT NULL,
    proposed_email VARCHAR(255)  NOT NULL,
    proposed_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    state          VARCHAR(10)   NOT NULL DEFAULT 'WAITING' CHECK (state IN ('WAITING', 'APPROVED', 'REFUSED', 'WITHDRAWN')),
    decided_by     UUID,
    decided_email  VARCHAR(255),
    decided_at     TIMESTAMPTZ,
    CHECK (state <> 'APPROVED' OR (decided_by IS NOT NULL AND decided_by <> proposed_by))
);
CREATE UNIQUE INDEX uq_module_price_waiting ON module_price_proposals (module_key) WHERE state = 'WAITING';

-- ── Company export ────────────────────────────────────────────────────────────────────────────────────────────────

CREATE TABLE company_exports (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID         NOT NULL REFERENCES tenants (id),
    state       VARCHAR(10)  NOT NULL DEFAULT 'WAITING' CHECK (state IN ('WAITING', 'RUNNING', 'READY', 'FAILED', 'EXPIRED')),
    asked_by    UUID         NOT NULL,
    asked_name  VARCHAR(255),
    asked_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    started_at  TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    expires_at  TIMESTAMPTZ,
    tries       INTEGER      NOT NULL DEFAULT 0,
    problem     VARCHAR(500),
    size_bytes  BIGINT,
    sha256      VARCHAR(64),
    records     BIGINT,
    files       BIGINT,
    report      JSONB,                                   -- every table: exported with its number of rows, or left out with the reason
    link_hash   VARCHAR(64),                             -- the download link: works for five minutes
    link_until  TIMESTAMPTZ,
    downloads   INTEGER      NOT NULL DEFAULT 0,
    last_download_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX uq_company_export_running ON company_exports (tenant_id) WHERE state IN ('WAITING', 'RUNNING');
CREATE INDEX idx_company_exports ON company_exports (tenant_id, asked_at DESC);

CREATE TABLE company_export_parts (
    export_id   UUID         NOT NULL REFERENCES company_exports (id) ON DELETE CASCADE,
    tenant_id   UUID         NOT NULL,
    part        INTEGER      NOT NULL,
    storage_key VARCHAR(500) NOT NULL,
    PRIMARY KEY (export_id, part)
);

-- ── Closing a company ─────────────────────────────────────────────────────────────────────────────────────────────

CREATE TABLE company_closures (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL REFERENCES tenants (id),
    state          VARCHAR(10)  NOT NULL DEFAULT 'ASKED' CHECK (state IN ('ASKED', 'WAITING', 'CANCELLED', 'CLOSED')),
    asked_by       UUID         NOT NULL,
    asked_name     VARCHAR(255),
    asked_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reason         VARCHAR(500),
    confirmed_by   UUID,
    confirmed_name VARCHAR(255),
    confirmed_at   TIMESTAMPTZ,
    only_owner     BOOLEAN      NOT NULL DEFAULT FALSE,   -- nobody else could confirm; the owner confirmed twice
    closes_at      TIMESTAMPTZ,
    reminded_at    TIMESTAMPTZ,
    cancelled_by   UUID,
    cancelled_name VARCHAR(255),
    cancelled_at   TIMESTAMPTZ,
    closed_at      TIMESTAMPTZ,
    CHECK (confirmed_by IS NULL OR confirmed_by <> asked_by OR only_owner),
    CHECK (closes_at IS NULL OR closes_at >= confirmed_at + interval '30 days'),
    CHECK (state <> 'CLOSED' OR closed_at >= closes_at)
);
CREATE UNIQUE INDEX uq_company_closure_open ON company_closures (tenant_id) WHERE state IN ('ASKED', 'WAITING');
CREATE INDEX idx_company_closures_due ON company_closures (closes_at) WHERE state = 'WAITING';

-- ── Retention ─────────────────────────────────────────────────────────────────────────────────────────────────────

CREATE TABLE retention_rules (
    rule_key     VARCHAR(40) PRIMARY KEY,
    scope        VARCHAR(10)  NOT NULL CHECK (scope IN ('PLATFORM', 'CLOSED')),   -- technical records of everybody, or the records of a company that has closed
    title        VARCHAR(150) NOT NULL,
    months       INTEGER      NOT NULL CHECK (months BETWEEN 1 AND 600),
    basis        VARCHAR(500) NOT NULL,
    confirmed_by VARCHAR(200),                           -- the adviser who confirmed the period; needed before the rule may delete
    mode         VARCHAR(10)  NOT NULL DEFAULT 'DRY_RUN' CHECK (mode IN ('DRY_RUN', 'ON')),
    updated_by   VARCHAR(255),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sort_order   INTEGER      NOT NULL,
    CHECK (mode = 'DRY_RUN' OR confirmed_by IS NOT NULL)
);

CREATE TABLE retention_runs (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    state          VARCHAR(10)  NOT NULL CHECK (state IN ('DRY_RUN', 'ASKED', 'RUNNING', 'DONE', 'FAILED', 'REFUSED')),
    asked_by       UUID,                                 -- null = the monthly dry run
    asked_email    VARCHAR(255),
    asked_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_by     UUID,
    decided_email  VARCHAR(255),
    decided_at     TIMESTAMPTZ,
    finished_at    TIMESTAMPTZ,
    result         JSONB        NOT NULL DEFAULT '[]',   -- what would be removed; what was removed once DONE
    problem        VARCHAR(500),
    CHECK (state NOT IN ('RUNNING', 'DONE') OR (decided_by IS NOT NULL AND decided_by <> asked_by))
);
CREATE UNIQUE INDEX uq_retention_run_open ON retention_runs ((TRUE)) WHERE state IN ('ASKED', 'RUNNING');

INSERT INTO retention_rules (rule_key, scope, title, months, basis, sort_order) VALUES
    ('SIGN_IN_SESSIONS', 'PLATFORM', 'Ended sign-in sessions: network address and browser', 12, 'Security evidence. Proposal: 12 months. To be confirmed.', 10),
    ('LEGAL_ADDRESS',    'PLATFORM', 'Network address kept with an acceptance of the terms (the acceptance itself stays)', 12, 'Audit tab 9: keep the network address for 12 months as evidence.', 20),
    ('NOTIFICATIONS',    'PLATFORM', 'Notifications inside HandyFlow', 24, 'No legal duty known. Proposal: 24 months. To be confirmed.', 30),
    ('AI_LOG',           'PLATFORM', 'Log of AI calls', 36, 'Accountability under POPIA. Proposal: 36 months. To be confirmed.', 40),
    ('CLOSED_TAX',       'CLOSED',   'Closed company: accounting, invoices and other tax records', 84, 'Tax and company law ask for some years after the last entry. Proposal: 7 years. A tax adviser must confirm.', 100),
    ('CLOSED_LABOUR',    'CLOSED',   'Closed company: employees and payroll', 84, 'Labour and tax law. Proposal: 7 years. A labour adviser must confirm.', 110),
    ('CLOSED_HEALTH',    'CLOSED',   'Closed company: patient records', 240, 'Health record rules differ, and children count from the age of 18. Proposal: 20 years. A health adviser must confirm.', 120),
    ('CLOSED_OTHER',     'CLOSED',   'Closed company: everything else', 12, 'Proposal: 12 months after closing. To be confirmed.', 130);

-- ── Breach register ───────────────────────────────────────────────────────────────────────────────────────────────

CREATE TABLE privacy_breaches (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    number         INTEGER GENERATED ALWAYS AS IDENTITY,
    title          VARCHAR(200)  NOT NULL,
    what_happened  TEXT          NOT NULL,
    found_at       TIMESTAMPTZ   NOT NULL,
    happened_from  TIMESTAMPTZ,
    severity       VARCHAR(10)   NOT NULL CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH')),
    data_kinds     TEXT[]        NOT NULL DEFAULT '{}',
    people         INTEGER       CHECK (people >= 0),     -- an estimate; null = not known yet
    our_role       VARCHAR(12)   NOT NULL CHECK (our_role IN ('OPERATOR', 'RESPONSIBLE', 'BOTH')),
    ticket_id      UUID,                                 -- the message in the platform inbox it began with
    officer_email  VARCHAR(255)  NOT NULL,
    state          VARCHAR(10)   NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'CLOSED')),
    created_by     UUID          NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    closed_at      TIMESTAMPTZ,
    closed_email   VARCHAR(255)
);

CREATE TABLE privacy_breach_steps (
    breach_id  UUID         NOT NULL REFERENCES privacy_breaches (id) ON DELETE CASCADE,
    step       VARCHAR(20)  NOT NULL CHECK (step IN ('CONTAINED', 'ASSESSED', 'CUSTOMERS_TOLD', 'REGULATOR_TOLD', 'PEOPLE_TOLD', 'LEARNED')),
    done_at    TIMESTAMPTZ  NOT NULL,
    note       TEXT         NOT NULL,
    reference  VARCHAR(100),
    not_needed BOOLEAN      NOT NULL DEFAULT FALSE,
    by_email   VARCHAR(255) NOT NULL,
    written_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (breach_id, step)
);

CREATE TABLE privacy_breach_companies (
    breach_id    UUID        NOT NULL REFERENCES privacy_breaches (id) ON DELETE CASCADE,
    tenant_id    UUID        NOT NULL REFERENCES tenants (id),
    added_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    message      TEXT,
    told_at      TIMESTAMPTZ,
    told_by      VARCHAR(255),
    told_to      INTEGER     NOT NULL DEFAULT 0,
    PRIMARY KEY (breach_id, tenant_id)
);
CREATE INDEX idx_privacy_breach_companies ON privacy_breach_companies (tenant_id, told_at DESC);

-- ── AI ────────────────────────────────────────────────────────────────────────────────────────────────────────────

CREATE TABLE ai_feature_settings (
    tenant_id    UUID         NOT NULL REFERENCES tenants (id),
    feature_key  VARCHAR(40)  NOT NULL,
    enabled      BOOLEAN      NOT NULL DEFAULT FALSE,
    changed_by   UUID,
    changed_name VARCHAR(255),
    changed_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, feature_key)
);
-- The clinic's own switch moves here. clinic_ai_settings stays and is no longer read.
INSERT INTO ai_feature_settings (tenant_id, feature_key, enabled, changed_by, changed_at)
SELECT tenant_id, 'CLINIC_LAB', lab_ai_enabled, updated_by, updated_at FROM clinic_ai_settings WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = clinic_ai_settings.tenant_id);

-- Who asked, about which record, which model and when. Never the question or the answer.
CREATE TABLE ai_call_log (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL REFERENCES tenants (id),
    feature_key   VARCHAR(40)  NOT NULL,
    user_id       UUID,
    user_name     VARCHAR(255),
    record_type   VARCHAR(40)  NOT NULL,
    record_id     UUID,
    provider      VARCHAR(40)  NOT NULL,
    model         VARCHAR(80)  NOT NULL,
    outcome       VARCHAR(12)  NOT NULL CHECK (outcome IN ('ANSWERED', 'FAILED', 'REFUSED')),
    removed       INTEGER      NOT NULL DEFAULT 0,       -- how many names and numbers were taken out of the question
    millis        INTEGER,
    asked_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_ai_call_log ON ai_call_log (tenant_id, asked_at DESC, id);

-- ── Rights ────────────────────────────────────────────────────────────────────────────────────────────────────────

INSERT INTO permissions (id, name, description, module_key, resource, verb, sensitivity, grantable_by, administrator_holds, needs_second_factor) VALUES
    (gen_random_uuid(), 'PRIVACY_MANAGE', 'Export all data of the company, close the company, choose what HandyFlow support may see and switch AI on or off', 'core', 'PRIVACY', 'MANAGE', 'SENSITIVE', 'OWNER', FALSE, TRUE);
INSERT INTO role_permissions (role_id, permission_id) SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name = 'PRIVACY_MANAGE' WHERE r.system_key = 'OWNER';

-- ── Row-level security: the module of each new table ──────────────────────────────────────────────────────────────

INSERT INTO hf_rls_tables (table_name, module) SELECT t, 'platform' FROM unnest(ARRAY['support_session_views', 'support_data_permissions', 'company_exports', 'company_export_parts', 'company_closures',
    'privacy_breach_companies', 'ai_feature_settings', 'ai_call_log']) t ON CONFLICT (table_name) DO NOTHING;
