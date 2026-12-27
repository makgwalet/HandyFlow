-- V1532: field workers. A worker is a membership (users.member_type = 'WORKER') that belongs to a staff record in HR and signs in with a staff number and a PIN on a
-- registered phone. Such a membership reaches one app and never the web.
--
--   * Somebody who already has a web sign-in keeps it: the PIN is added to that membership, so one person stays one record with one history.
--   * users.email may not be empty, and many workers have no address. Their row gets worker-<id>@worker.invalid. Nothing can be delivered there (RFC 2606), nobody can sign in
--     with it because its password matches nothing, and EmailService does not try.
--   * No row of accounts is made: an account belongs to an address or a number that its owner has proved (V1528), and nobody proves a phone number yet.
--   * The Guard app is not touched. Its own tables stay until its move (docs/mobile/GUARD_MOVE_PLAN.md).
--
-- Undo (workers cannot sign in any more; their history in the applications stays):
--   DROP TABLE worker_activity_days, sync_items, worker_sessions, worker_activation_codes, worker_devices, worker_apps, workers, worker_settings;
--   UPDATE users SET status = 'INACTIVE' WHERE member_type = 'WORKER';
--   DELETE FROM permissions WHERE name IN ('WORKER_MANAGE', 'DEVICE_MANAGE');
--   DELETE FROM roles WHERE system_key LIKE 'APP:%';  ALTER TABLE roles DROP CONSTRAINT ck_roles_system_key;
--   ALTER TABLE roles ADD CONSTRAINT ck_roles_system_key CHECK (system_key IN ('OWNER', 'ADMINISTRATOR', 'BEFORE_SPLIT'));

CREATE TABLE worker_settings (
    tenant_id     UUID        PRIMARY KEY REFERENCES tenants (id) ON DELETE CASCADE,
    offline_hours INTEGER     NOT NULL DEFAULT 72 CONSTRAINT ck_worker_settings_offline CHECK (offline_hours BETWEEN 1 AND 72),
    updated_by    UUID,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON COLUMN worker_settings.offline_hours IS 'How long a phone may work without contact. A company can make it shorter than 72, never longer';

CREATE TABLE workers (
    membership_id    UUID         PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    tenant_id        UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    employee_id      UUID         NOT NULL,
    staff_no         VARCHAR(30)  NOT NULL,
    phone            VARCHAR(20),
    pin_hash         VARCHAR(100) NOT NULL,
    pin_must_change  BOOLEAN      NOT NULL DEFAULT TRUE,
    pin_set_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    pin_failures     INTEGER      NOT NULL DEFAULT 0,
    pin_locked_until TIMESTAMPTZ,
    created_by       UUID,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    left_at          TIMESTAMPTZ,
    CONSTRAINT uq_workers_member UNIQUE (tenant_id, membership_id)
);
CREATE UNIQUE INDEX uq_workers_staff_no ON workers (tenant_id, upper(staff_no)) WHERE left_at IS NULL;
CREATE UNIQUE INDEX uq_workers_employee ON workers (tenant_id, employee_id) WHERE left_at IS NULL;
CREATE INDEX idx_workers_phone ON workers (tenant_id, phone) WHERE phone IS NOT NULL;
COMMENT ON COLUMN workers.employee_id IS 'hr_employees.id';
COMMENT ON COLUMN workers.left_at IS 'The person came back after their membership had ended and has a newer line';
COMMENT ON COLUMN workers.phone IS 'Digits only, with the country code. Not unique: two people may share a phone';

CREATE TABLE worker_apps (
    tenant_id     UUID        NOT NULL,
    membership_id UUID        NOT NULL,
    app           VARCHAR(30) NOT NULL,
    added_by      UUID,
    added_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (membership_id, app),
    FOREIGN KEY (tenant_id, membership_id) REFERENCES workers (tenant_id, membership_id) ON DELETE CASCADE
);

CREATE TABLE worker_devices (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    app            VARCHAR(30)  NOT NULL,
    name           VARCHAR(100) NOT NULL,
    model          VARCHAR(100),
    public_key     VARCHAR(100) NOT NULL,
    membership_id  UUID,
    revoked_at     TIMESTAMPTZ,
    revoked_by     UUID,
    revoke_reason  VARCHAR(300),
    activated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_seen_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_signed_ms BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_worker_devices UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, membership_id) REFERENCES workers (tenant_id, membership_id) ON DELETE CASCADE
);
CREATE INDEX idx_worker_devices_member ON worker_devices (tenant_id, membership_id);
COMMENT ON COLUMN worker_devices.public_key IS 'Ed25519, 32 bytes in base64url. The private half never leaves the phone';
COMMENT ON COLUMN worker_devices.membership_id IS 'The one person this phone is for. NULL: a shared phone';
COMMENT ON COLUMN worker_devices.last_signed_ms IS 'Time of the last signed request by the clock of the phone. An older or equal one is a repeat and is refused';

CREATE TABLE worker_activation_codes (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    app           VARCHAR(30)  NOT NULL,
    membership_id UUID,
    device_name   VARCHAR(100) NOT NULL,
    code_hash     VARCHAR(64)  NOT NULL UNIQUE,
    expires_at    TIMESTAMPTZ  NOT NULL,
    used_at       TIMESTAMPTZ,
    device_id     UUID,
    created_by    UUID,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    FOREIGN KEY (tenant_id, membership_id) REFERENCES workers (tenant_id, membership_id) ON DELETE CASCADE
);

CREATE TABLE worker_sessions (
    id             UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID        NOT NULL,
    device_id      UUID        NOT NULL,
    membership_id  UUID        NOT NULL,
    app            VARCHAR(30) NOT NULL,
    token_hash     VARCHAR(64) NOT NULL UNIQUE,
    previous_hash  VARCHAR(64),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_used_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at     TIMESTAMPTZ NOT NULL,
    handed_over_at TIMESTAMPTZ,
    ended_at       TIMESTAMPTZ,
    end_reason     VARCHAR(100),
    FOREIGN KEY (tenant_id, device_id) REFERENCES worker_devices (tenant_id, id) ON DELETE CASCADE,
    FOREIGN KEY (tenant_id, membership_id) REFERENCES workers (tenant_id, membership_id) ON DELETE CASCADE
);
CREATE INDEX idx_worker_sessions_device ON worker_sessions (device_id) WHERE ended_at IS NULL;
CREATE INDEX idx_worker_sessions_previous ON worker_sessions (previous_hash);
COMMENT ON COLUMN worker_sessions.handed_over_at IS 'Somebody else signed in on this shared phone. From then on this session only sends work that was already saved';

-- One line for each thing a phone sent. The ID is made on the phone, so sending it again gives the first answer.
CREATE TABLE sync_items (
    tenant_id       UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    app             VARCHAR(30)  NOT NULL,
    id              UUID         NOT NULL,
    membership_id   UUID         NOT NULL,
    device_id       UUID         NOT NULL,
    type            VARCHAR(40)  NOT NULL,
    payload         JSONB,
    payload_hash    VARCHAR(64)  NOT NULL,
    captured_at     TIMESTAMPTZ  NOT NULL,
    captured_offset VARCHAR(6),
    received_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    state           VARCHAR(10)  NOT NULL CONSTRAINT ck_sync_items_state CHECK (state IN ('SYNCED', 'REJECTED', 'CONFLICT')),
    code            VARCHAR(60),
    message         VARCHAR(500),
    review          VARCHAR(30),
    reviewed_by     UUID,
    reviewed_at     TIMESTAMPTZ,
    review_note     VARCHAR(500),
    PRIMARY KEY (tenant_id, app, id)
);
CREATE INDEX idx_sync_items_review ON sync_items (tenant_id, received_at) WHERE reviewed_at IS NULL AND (state = 'CONFLICT' OR review IS NOT NULL);
COMMENT ON COLUMN sync_items.payload IS 'Kept only while somebody may still have to decide about it; emptied once it is in the application or was closed';
COMMENT ON COLUMN sync_items.review IS 'Why somebody should look at it although it was accepted, for example AFTER_END: it was sent after the person had left';

CREATE TABLE worker_activity_days (
    tenant_id     UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    membership_id UUID        NOT NULL,
    app           VARCHAR(30) NOT NULL,
    day           DATE        NOT NULL,
    first_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, day, membership_id, app)
);
COMMENT ON TABLE worker_activity_days IS 'For billing: a person used an app on a day, by signing in with the PIN or by work captured that day. No foreign key to users, because an invoice must stay explainable';

-- ── Rights and roles ────────────────────────────────────────────────────────────────────────────────────────────────
INSERT INTO permissions (id, name, description, module_key, resource, verb, sensitivity, grantable_by, administrator_holds) VALUES
    (gen_random_uuid(), 'WORKER_MANAGE', 'Add field workers, give them an app, reset their PIN and settle what their phones could not send', 'core', 'WORKER', 'MANAGE', 'SENSITIVE', 'ADMIN', TRUE),
    (gen_random_uuid(), 'DEVICE_MANAGE', 'Register the phones of field workers and block a lost one', 'core', 'DEVICE', 'MANAGE', 'SENSITIVE', 'ADMIN', TRUE);
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.name IN ('WORKER_MANAGE', 'DEVICE_MANAGE') WHERE r.system_key IN ('OWNER', 'ADMINISTRATOR');

-- One role per app and company, made when the first worker gets the app.
ALTER TABLE roles DROP CONSTRAINT ck_roles_system_key;
ALTER TABLE roles ADD CONSTRAINT ck_roles_system_key CHECK (system_key IN ('OWNER', 'ADMINISTRATOR', 'BEFORE_SPLIT') OR system_key LIKE 'APP:%');
