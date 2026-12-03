-- V1083: Accountant read permissions, split out of ACCOUNTANT_READ.
--
-- ACCOUNTANT_READ opened every screen: a junior who only needed the client list could also read FICA identity
-- documents, workpapers, journals, fee notes and the practice's profitability. This adds one read permission per area.
--
-- Nobody's access changes:
--   * every role that holds ACCOUNTANT_READ is given every permission below, so it can read exactly what it could before;
--   * the endpoints accept the new permission OR ACCOUNTANT_READ until the old permission is taken off the roles.
-- To make a role narrower, take ACCOUNTANT_READ off it and leave only the areas it needs. ACCOUNTANT_CLIENT_READ is the
-- base: clients, deadlines, time, letters, schedules, document requests, assignments and engagements.
-- Known limit: the dashboard and the client detail page are base reads, and they include a few fee note and journal
-- summary lines. Splitting those summaries out is a later change.
-- Re-runnable.

INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ACCOUNTANT_CLIENT_READ',    'Read practice clients, deadlines, time, letters, service schedules, document requests and assignments'),
    (gen_random_uuid(), 'ACCOUNTANT_FICA_READ',      'Read and download FICA/KYC identity documents'),
    (gen_random_uuid(), 'ACCOUNTANT_FINANCE_READ',   'Read client journals, trial balances, charts of accounts, fee notes, payments and debtors'),
    (gen_random_uuid(), 'ACCOUNTANT_PRACTICE_READ',  'Read workload, work in progress, profitability, the attention list, staff time summary and the practice profile'),
    (gen_random_uuid(), 'ACCOUNTANT_WORKPAPER_READ', 'Read and download workpaper folders, files and their audit log')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key,
       resource = v.resource,
       verb = v.verb,
       sensitivity = v.sensitivity,
       requires_second_person = v.requires_second_person,
       grantable_by = v.grantable_by
  FROM (VALUES
    ('ACCOUNTANT_CLIENT_READ',    'accountant', 'client',    'READ', 'NORMAL',    false, 'ADMIN'),
    ('ACCOUNTANT_FICA_READ',      'accountant', 'fica',      'READ', 'SENSITIVE', false, 'ADMIN'),
    ('ACCOUNTANT_FINANCE_READ',   'accountant', 'finance',   'READ', 'FINANCIAL', false, 'ADMIN'),
    ('ACCOUNTANT_PRACTICE_READ',  'accountant', 'practice',  'READ', 'FINANCIAL', false, 'ADMIN'),
    ('ACCOUNTANT_WORKPAPER_READ', 'accountant', 'workpaper', 'READ', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

-- Everyone who holds ACCOUNTANT_READ keeps being able to read everything it covered.
INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_READ'
  JOIN permissions np ON np.name IN (
       'ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_FICA_READ', 'ACCOUNTANT_FINANCE_READ',
       'ACCOUNTANT_PRACTICE_READ', 'ACCOUNTANT_WORKPAPER_READ')
ON CONFLICT DO NOTHING;
