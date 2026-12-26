-- V1529: who holds which role, given by whom, why, from when until when, and up to which amount. Filled from user_roles and compared with it for every person;
-- if anybody would gain or lose one right, this migration stops and nothing has changed.
--
-- user_roles stays as a view of the assignments that count now, because about thirty queries in the modules read it. They need no change, and an assignment that has
-- not started, has ended or was taken away is not in it. Writing to the view still works (JPA, older code) and goes to role_assignments.
-- The old table is kept as user_roles_before_v1529 until a later release drops it.
--
-- Undo (before the version without assignments is started again):
--   CREATE TABLE user_roles_now AS SELECT * FROM user_roles;
--   DROP VIEW user_roles CASCADE;  -- also takes contracting_permission_fallback_report; its text is below
--   ALTER TABLE user_roles_before_v1529 RENAME TO user_roles;  TRUNCATE user_roles;  INSERT INTO user_roles SELECT * FROM user_roles_now;  DROP TABLE user_roles_now;
--   DROP TRIGGER users_access_version ON users;  DROP TRIGGER role_permissions_given ON role_permissions;  DROP TRIGGER role_permissions_taken ON role_permissions;
--   DROP TABLE role_assignments, access_conversion_checks;
--   DROP FUNCTION role_assignments_changed(), role_permissions_changed(), users_access_changed(), user_roles_insert(), user_roles_delete();
--   ALTER TABLE users DROP COLUMN access_version, DROP COLUMN member_type, DROP COLUMN ends_at, DROP COLUMN ended_reason;

ALTER TABLE users
    ADD COLUMN member_type    VARCHAR(10) NOT NULL DEFAULT 'STAFF' CONSTRAINT ck_users_member_type CHECK (member_type IN ('STAFF', 'WORKER', 'EXTERNAL')),
    ADD COLUMN ends_at        TIMESTAMPTZ,
    ADD COLUMN ended_reason   VARCHAR(500),
    ADD COLUMN access_version INTEGER     NOT NULL DEFAULT 0;
COMMENT ON COLUMN users.ends_at IS 'From this moment the membership gives nothing any more, whatever status says. A job sets the status shortly after';
COMMENT ON COLUMN users.access_version IS 'Raised by triggers whenever what this person may do changes. A token made with a lower one is refused (MembershipVersions)';
CREATE INDEX idx_users_ending ON users (ends_at) WHERE ends_at IS NOT NULL AND status = 'ACTIVE';

CREATE TABLE role_assignments (
    id             UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    membership_id  UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id        UUID          NOT NULL REFERENCES roles (id) ON DELETE CASCADE,
    granted_by     UUID,
    granted_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    reason         VARCHAR(500),
    starts_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    ends_at        TIMESTAMPTZ,
    approval_limit NUMERIC(14, 2),
    revoked_at     TIMESTAMPTZ,
    revoked_by     UUID,
    revoke_reason  VARCHAR(500),
    CONSTRAINT ck_role_assignments_dates CHECK (ends_at IS NULL OR ends_at > starts_at),
    CONSTRAINT ck_role_assignments_limit CHECK (approval_limit IS NULL OR approval_limit >= 0)
);
COMMENT ON COLUMN role_assignments.granted_by IS 'Membership ID of the giver. NULL: the system, for example at sign-up or by the conversion of V1529';
COMMENT ON COLUMN role_assignments.approval_limit IS 'In rand, for the approvals that this role gives. NULL: no limit from here';
-- One open line per role. A line that has only run out by its date is closed when the role is given again.
CREATE UNIQUE INDEX uq_role_assignments_open ON role_assignments (membership_id, role_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_role_assignments_role ON role_assignments (role_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_role_assignments_tenant ON role_assignments (tenant_id, membership_id);

INSERT INTO role_assignments (tenant_id, membership_id, role_id, granted_at, starts_at, reason)
SELECT u.tenant_id, ur.user_id, ur.role_id, u.created_at::timestamptz, LEAST(u.created_at::timestamptz, now()), 'Held before roles were given with a date and a reason'
  FROM user_roles ur JOIN users u ON u.id = ur.user_id;

-- ── Old and new, person by person ───────────────────────────────────────────────────────────────────────────────────
CREATE TABLE access_conversion_checks (
    step          VARCHAR(20) NOT NULL,
    tenant_id     UUID        NOT NULL,
    user_id       UUID        NOT NULL,
    rights_before INTEGER     NOT NULL,
    rights_after  INTEGER     NOT NULL,
    lost          TEXT[]      NOT NULL,
    gained        TEXT[]      NOT NULL,
    checked_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (step, user_id)
);
COMMENT ON TABLE access_conversion_checks IS 'Proof that the conversions of V1529 and V1530 changed nobody''s rights: one line for each person and step';

INSERT INTO access_conversion_checks (step, tenant_id, user_id, rights_before, rights_after, lost, gained)
SELECT 'ASSIGNMENTS', u.tenant_id, u.id, cardinality(o.r), cardinality(n.r),
       ARRAY(SELECT unnest(o.r) EXCEPT SELECT unnest(n.r)), ARRAY(SELECT unnest(n.r) EXCEPT SELECT unnest(o.r))
  FROM users u
 CROSS JOIN LATERAL (SELECT ARRAY(SELECT DISTINCT p.name::text FROM user_roles x JOIN role_permissions rp ON rp.role_id = x.role_id JOIN permissions p ON p.id = rp.permission_id WHERE x.user_id = u.id) AS r) o
 CROSS JOIN LATERAL (SELECT ARRAY(SELECT DISTINCT p.name::text FROM role_assignments x JOIN role_permissions rp ON rp.role_id = x.role_id JOIN permissions p ON p.id = rp.permission_id
                                   WHERE x.membership_id = u.id AND x.revoked_at IS NULL AND x.starts_at <= now() AND (x.ends_at IS NULL OR x.ends_at > now())) AS r) n;

DO $$ DECLARE bad INTEGER; who TEXT;
BEGIN
    SELECT count(*), min(user_id::text) INTO bad, who FROM access_conversion_checks WHERE step = 'ASSIGNMENTS' AND (lost <> '{}' OR gained <> '{}');
    IF bad > 0 THEN RAISE EXCEPTION 'V1529 stopped: % people would gain or lose rights, for example user %. Nothing was changed.', bad, who; END IF;
END $$;

-- ── The switch ──────────────────────────────────────────────────────────────────────────────────────────────────────
DROP VIEW contracting_permission_fallback_report;
ALTER TABLE user_roles RENAME TO user_roles_before_v1529;
COMMENT ON TABLE user_roles_before_v1529 IS 'As it was when role_assignments took over. Not read by anything';

CREATE VIEW user_roles AS
    SELECT membership_id AS user_id, role_id FROM role_assignments WHERE revoked_at IS NULL AND starts_at <= now() AND (ends_at IS NULL OR ends_at > now());
COMMENT ON VIEW user_roles IS 'The assignments that count now. Read-only for new code; write with RoleAssignments';

-- As V771 made it.
CREATE VIEW contracting_permission_fallback_report AS
SELECT r.tenant_id, r.id AS role_id, r.name AS role_name, (SELECT count(*) FROM user_roles ur WHERE ur.role_id = r.id) AS users_in_role,
       h.p @> '{USER_READ}' AS relies_on_user_read, h.p @> '{USER_UPDATE}' AS relies_on_user_update, h.p @> '{CONTRACTS_READ}' AS has_contracts_read, h.p @> '{CONTRACTS_MANAGE}' AS has_contracts_manage,
       h.p @> '{CONTRACTS_SIGN}' AS has_contracts_sign, h.p @> '{CONTRACTS_ADMIN}' AS has_contracts_admin, h.p @> '{CONTRACTS_TEMPLATES}' AS has_contracts_templates
  FROM roles r CROSS JOIN LATERAL (SELECT ARRAY(SELECT p.name::text FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = r.id) AS p) h;

-- The giver and the reason come from the transaction when RoleAssignments set them: SELECT set_config('handyflow.giver', …, true).
CREATE FUNCTION user_roles_insert() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM user_roles x WHERE x.user_id = NEW.user_id AND x.role_id = NEW.role_id) THEN RETURN NEW; END IF;
    UPDATE role_assignments SET revoked_at = now(), revoke_reason = 'Given again' WHERE membership_id = NEW.user_id AND role_id = NEW.role_id AND revoked_at IS NULL;
    INSERT INTO role_assignments (tenant_id, membership_id, role_id, granted_by, reason)
    SELECT u.tenant_id, u.id, r.id, NULLIF(current_setting('handyflow.giver', true), '')::uuid, NULLIF(current_setting('handyflow.reason', true), '')
      FROM users u JOIN roles r ON r.id = NEW.role_id AND r.tenant_id = u.tenant_id WHERE u.id = NEW.user_id;
    IF NOT FOUND THEN RAISE EXCEPTION 'No such person and role in one company' USING ERRCODE = '23503'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER user_roles_insert INSTEAD OF INSERT ON user_roles FOR EACH ROW EXECUTE FUNCTION user_roles_insert();

CREATE FUNCTION user_roles_delete() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE role_assignments SET revoked_at = now(), revoked_by = NULLIF(current_setting('handyflow.giver', true), '')::uuid, revoke_reason = NULLIF(current_setting('handyflow.reason', true), '')
     WHERE membership_id = OLD.user_id AND role_id = OLD.role_id AND revoked_at IS NULL;
    RETURN OLD;
END $$;
CREATE TRIGGER user_roles_delete INSTEAD OF DELETE ON user_roles FOR EACH ROW EXECUTE FUNCTION user_roles_delete();

-- ── The access version: raised by the database, so that no path can forget it ──────────────────────────────────────
CREATE FUNCTION role_assignments_changed() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE users SET access_version = access_version + 1 WHERE id = COALESCE(NEW.membership_id, OLD.membership_id);
    RETURN NULL;
END $$;
CREATE TRIGGER role_assignments_changed AFTER INSERT OR UPDATE OR DELETE ON role_assignments FOR EACH ROW EXECUTE FUNCTION role_assignments_changed();

CREATE FUNCTION role_permissions_changed() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE users SET access_version = access_version + 1
     WHERE id IN (SELECT a.membership_id FROM role_assignments a WHERE a.revoked_at IS NULL AND a.role_id IN (SELECT DISTINCT c.role_id FROM changed c));
    RETURN NULL;
END $$;
CREATE TRIGGER role_permissions_given AFTER INSERT ON role_permissions REFERENCING NEW TABLE AS changed FOR EACH STATEMENT EXECUTE FUNCTION role_permissions_changed();
CREATE TRIGGER role_permissions_taken AFTER DELETE ON role_permissions REFERENCING OLD TABLE AS changed FOR EACH STATEMENT EXECUTE FUNCTION role_permissions_changed();

CREATE FUNCTION users_access_changed() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status IS DISTINCT FROM OLD.status OR NEW.ends_at IS DISTINCT FROM OLD.ends_at THEN NEW.access_version := OLD.access_version + 1; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER users_access_version BEFORE UPDATE ON users FOR EACH ROW EXECUTE FUNCTION users_access_changed();
