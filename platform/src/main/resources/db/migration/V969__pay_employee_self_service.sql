-- Employee self-service: who may sign in as which employee, and which tax certificate periods are shown to employees.

CREATE TABLE IF NOT EXISTS pay_employee_access (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL,
    pay_client_id    UUID NOT NULL REFERENCES pay_clients(id),
    pay_employee_id  UUID NOT NULL,
    portal_user_id   UUID,
    invite_email     VARCHAR(255) NOT NULL,
    status           VARCHAR(8) NOT NULL DEFAULT 'INVITED',      -- INVITED | ACTIVE | REVOKED | LOCKED
    token_hash       VARCHAR(64),                                -- SHA-256 of the emailed token; the token itself is never stored
    token_expires_at TIMESTAMPTZ,
    failed_attempts  INT NOT NULL DEFAULT 0,
    invited_by       UUID,
    invited_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    accepted_at      TIMESTAMPTZ,
    revoked_by       UUID,
    revoked_at       TIMESTAMPTZ,
    version          BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pay_employee_access_status CHECK (status IN ('INVITED','ACTIVE','REVOKED','LOCKED'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_pay_employee_access_token ON pay_employee_access (token_hash) WHERE token_hash IS NOT NULL;
-- one live access per employee: a new invite replaces a waiting one, and cannot sit beside an active one
CREATE UNIQUE INDEX IF NOT EXISTS uq_pay_employee_access_live ON pay_employee_access (pay_employee_id) WHERE status IN ('INVITED','ACTIVE');
CREATE INDEX IF NOT EXISTS idx_pay_employee_access_user ON pay_employee_access (portal_user_id) WHERE portal_user_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_pay_employee_access_client ON pay_employee_access (tenant_id, pay_client_id);

CREATE TABLE IF NOT EXISTS pay_certificate_releases (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    pay_client_id UUID NOT NULL REFERENCES pay_clients(id),
    period        VARCHAR(8) NOT NULL,
    tax_year      INT NOT NULL,
    released_by   UUID,
    released_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_pay_certificate_releases_period CHECK (period IN ('INTERIM','ANNUAL')),
    CONSTRAINT uq_pay_certificate_releases UNIQUE (pay_client_id, period, tax_year)
);

-- leave requests can now come from the employee
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pay_leave_requests_source') THEN
        ALTER TABLE pay_leave_requests DROP CONSTRAINT ck_pay_leave_requests_source;
    END IF;
    ALTER TABLE pay_leave_requests ADD CONSTRAINT ck_pay_leave_requests_source CHECK (source IN ('BUREAU','PORTAL','EMPLOYEE'));
END $$;
ALTER TABLE pay_leave_requests ALTER COLUMN source TYPE VARCHAR(8);
