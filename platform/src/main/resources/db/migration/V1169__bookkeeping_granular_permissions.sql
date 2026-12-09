-- Bookkeeping BK-9: the four actions that move money or lock the books get their own permissions, so a practice can
-- give someone "manage" without also letting them post journals, close months or bill clients.
--   BOOKKEEPING_JOURNAL_POST   post a journal              (granted to every role holding MANAGE or ADMIN, as today)
--   BOOKKEEPING_PERIOD_CLOSE   close a month               (granted to every role holding MANAGE or ADMIN, as today)
--   BOOKKEEPING_PERIOD_REOPEN  reopen a closed month       (granted to every role holding ADMIN, as today)
--   BOOKKEEPING_BILLING        generate/send invoices and record payments (granted to every role holding ADMIN, as today)
-- Nobody gains or loses anything on the day. BOOKKEEPING_ADMIN still does all four. Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'BOOKKEEPING_JOURNAL_POST',  'Post bookkeeping journals'),
    (gen_random_uuid(), 'BOOKKEEPING_PERIOD_CLOSE',  'Close a bookkeeping month'),
    (gen_random_uuid(), 'BOOKKEEPING_PERIOD_REOPEN', 'Reopen a closed bookkeeping month'),
    (gen_random_uuid(), 'BOOKKEEPING_BILLING',       'Generate and send client invoices and record payments')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb, sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('BOOKKEEPING_JOURNAL_POST',  'bookkeeping', 'journal', 'POST',    'SENSITIVE', false, 'ADMIN'),
    ('BOOKKEEPING_PERIOD_CLOSE',  'bookkeeping', 'period',  'CLOSE',   'SENSITIVE', false, 'ADMIN'),
    ('BOOKKEEPING_PERIOD_REOPEN', 'bookkeeping', 'period',  'REOPEN',  'SENSITIVE', false, 'ADMIN'),
    ('BOOKKEEPING_BILLING',       'bookkeeping', 'billing', 'MANAGE',  'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name IN ('BOOKKEEPING_MANAGE', 'BOOKKEEPING_ADMIN')
  JOIN permissions np ON np.name IN ('BOOKKEEPING_JOURNAL_POST', 'BOOKKEEPING_PERIOD_CLOSE')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'BOOKKEEPING_ADMIN'
  JOIN permissions np ON np.name IN ('BOOKKEEPING_PERIOD_REOPEN', 'BOOKKEEPING_BILLING')
ON CONFLICT DO NOTHING;
