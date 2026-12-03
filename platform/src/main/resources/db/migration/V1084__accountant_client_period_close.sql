-- V1084: closing and reopening a client's accounting month.
--
-- acc_periods.status has always allowed 'LOCKED' and createJournal refuses a locked month, but nothing ever set it,
-- so every client month stayed open for ever. This adds two permissions, an audit table, and (in the application)
-- endpoints to close a month and to reopen it with a reason.
--
-- Nobody's access changes in a way that matters: closing and reopening did not exist before, so the two permissions
-- go only to roles that hold ACCOUNTANT_SIGNOFF (the partner role). Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ACCOUNTANT_PERIOD_CLOSE',  'Close a client''s accounting month so no more journals can be dated in it'),
    (gen_random_uuid(), 'ACCOUNTANT_PERIOD_REOPEN', 'Reopen a closed client month, with a recorded reason')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key,
       resource = v.resource,
       verb = v.verb,
       sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person,
       grantable_by = v.grantable_by
  FROM (VALUES
    ('ACCOUNTANT_PERIOD_CLOSE',  'accountant', 'period', 'CLOSE',  'FINANCIAL', false, 'ADMIN'),
    ('ACCOUNTANT_PERIOD_REOPEN', 'accountant', 'period', 'REOPEN', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_SIGNOFF'
  JOIN permissions np ON np.name IN ('ACCOUNTANT_PERIOD_CLOSE', 'ACCOUNTANT_PERIOD_REOPEN')
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS acc_period_events (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id     UUID NOT NULL,
    client_id     UUID NOT NULL REFERENCES acc_clients(id) ON DELETE CASCADE,
    period_year   INTEGER NOT NULL,
    period_month  INTEGER NOT NULL CHECK (period_month BETWEEN 1 AND 12),
    action        VARCHAR(10) NOT NULL CHECK (action IN ('CLOSE', 'REOPEN')),
    reason        VARCHAR(500),
    acted_by      UUID,
    acted_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_acc_period_events_client ON acc_period_events (tenant_id, client_id, period_year, period_month, acted_at);
