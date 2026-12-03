-- V1082: Accountant permissions, split out of ACCOUNTANT_WRITE.
--
-- ACCOUNTANT_WRITE covered 47 endpoints: a clerk who could log time could also post a journal, record a payment and
-- sign nothing off only because sign-off already had its own permission. This adds one permission per kind of work.
--
-- Nobody's access changes:
--   * every role that holds ACCOUNTANT_WRITE is given every permission below, so it can do exactly what it could before;
--   * the endpoints accept the new permission OR ACCOUNTANT_WRITE until the old permission is taken off the roles.
-- To make a role narrower, take ACCOUNTANT_WRITE off it and leave only the permissions it needs. A role created
-- from now on that gets only (say) ACCOUNTANT_CLIENT_WRITE cannot post journals or record payments.
-- Reads are unchanged: ACCOUNTANT_READ still covers every screen. Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ACCOUNTANT_CLIENT_WRITE',     'Create, change and archive practice clients, and raise document requests'),
    (gen_random_uuid(), 'ACCOUNTANT_PORTAL_MANAGE',    'Invite client portal users and revoke their access'),
    (gen_random_uuid(), 'ACCOUNTANT_PRACTICE_MANAGE',  'Change the practice profile'),
    (gen_random_uuid(), 'ACCOUNTANT_FICA_WRITE',       'Upload and delete FICA documents'),
    (gen_random_uuid(), 'ACCOUNTANT_FICA_APPROVE',     'Verify FICA documents and mark a client''s FICA complete'),
    (gen_random_uuid(), 'ACCOUNTANT_TAX_WRITE',        'Generate tax deadlines and record filings'),
    (gen_random_uuid(), 'ACCOUNTANT_JOURNAL_WRITE',    'Create journals, submit them for review, and manage the client chart of accounts'),
    (gen_random_uuid(), 'ACCOUNTANT_JOURNAL_POST',     'Approve and post a journal prepared by someone else'),
    (gen_random_uuid(), 'ACCOUNTANT_BILLING_WRITE',    'Create and send fee notes, and bill service runs'),
    (gen_random_uuid(), 'ACCOUNTANT_PAYMENT_RECORD',   'Record a payment received against a fee note'),
    (gen_random_uuid(), 'ACCOUNTANT_TIME_WRITE',       'Log, change and delete time entries'),
    (gen_random_uuid(), 'ACCOUNTANT_ENGAGEMENT_WRITE', 'Engagement letters, service schedules, and preparing, reviewing and sending back a financial year'),
    (gen_random_uuid(), 'ACCOUNTANT_WORKPAPER_WRITE',  'Workpaper folders and files: upload, delete, restore and mark prepared'),
    (gen_random_uuid(), 'ACCOUNTANT_WORKPAPER_REVIEW', 'Mark a workpaper file reviewed')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key,
       resource = v.resource,
       verb = v.verb,
       sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person,
       grantable_by = v.grantable_by
  FROM (VALUES
    ('ACCOUNTANT_CLIENT_WRITE',     'accountant', 'client',     'WRITE',   'NORMAL',    false, 'ADMIN'),
    ('ACCOUNTANT_PORTAL_MANAGE',    'accountant', 'portal',     'MANAGE',  'SENSITIVE', false, 'ADMIN'),
    ('ACCOUNTANT_PRACTICE_MANAGE',  'accountant', 'practice',   'MANAGE',  'SENSITIVE', false, 'ADMIN'),
    ('ACCOUNTANT_FICA_WRITE',       'accountant', 'fica',       'WRITE',   'NORMAL',    false, 'ADMIN'),
    ('ACCOUNTANT_FICA_APPROVE',     'accountant', 'fica',       'APPROVE', 'SENSITIVE', false, 'ADMIN'),
    ('ACCOUNTANT_TAX_WRITE',        'accountant', 'tax',        'WRITE',   'NORMAL',    false, 'ADMIN'),
    ('ACCOUNTANT_JOURNAL_WRITE',    'accountant', 'journal',    'WRITE',   'FINANCIAL', false, 'ADMIN'),
    ('ACCOUNTANT_JOURNAL_POST',     'accountant', 'journal',    'POST',    'FINANCIAL', false, 'ADMIN'),
    ('ACCOUNTANT_BILLING_WRITE',    'accountant', 'billing',    'WRITE',   'FINANCIAL', false, 'ADMIN'),
    ('ACCOUNTANT_PAYMENT_RECORD',   'accountant', 'payment',    'RECORD',  'FINANCIAL', false, 'ADMIN'),
    ('ACCOUNTANT_TIME_WRITE',       'accountant', 'time',       'WRITE',   'NORMAL',    false, 'ADMIN'),
    ('ACCOUNTANT_ENGAGEMENT_WRITE', 'accountant', 'engagement', 'WRITE',   'NORMAL',    false, 'ADMIN'),
    ('ACCOUNTANT_WORKPAPER_WRITE',  'accountant', 'workpaper',  'WRITE',   'NORMAL',    false, 'ADMIN'),
    ('ACCOUNTANT_WORKPAPER_REVIEW', 'accountant', 'workpaper',  'REVIEW',  'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

-- Everyone who holds ACCOUNTANT_WRITE keeps being able to do everything it covered.
INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_WRITE'
  JOIN permissions np ON np.name IN (
       'ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_PORTAL_MANAGE', 'ACCOUNTANT_PRACTICE_MANAGE', 'ACCOUNTANT_FICA_WRITE',
       'ACCOUNTANT_FICA_APPROVE', 'ACCOUNTANT_TAX_WRITE', 'ACCOUNTANT_JOURNAL_WRITE', 'ACCOUNTANT_JOURNAL_POST',
       'ACCOUNTANT_BILLING_WRITE', 'ACCOUNTANT_PAYMENT_RECORD', 'ACCOUNTANT_TIME_WRITE', 'ACCOUNTANT_ENGAGEMENT_WRITE',
       'ACCOUNTANT_WORKPAPER_WRITE', 'ACCOUNTANT_WORKPAPER_REVIEW')
ON CONFLICT DO NOTHING;
