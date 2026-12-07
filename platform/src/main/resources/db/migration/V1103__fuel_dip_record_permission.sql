-- Fuel audit E3: recording a dip is the check on the person who dispenses, so it gets its own permission.
-- Until now it needed FUEL_OPERATIONS_MANAGE, the same permission that receives and dispatches fuel.
--
-- Nobody loses dip access on deploy: every role that holds FUEL_OPERATIONS_MANAGE (and ADMIN) is given FUEL_DIP_RECORD.
-- FUEL_MANAGE still works everywhere it did. A tenant that wants real separation then removes FUEL_DIP_RECORD from
-- the dispensing roles, or builds a dipper role from FUEL_READ + FUEL_DIP_RECORD.
INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'FUEL_DIP_RECORD', 'Record physical dip readings of fuel tanks. Keep this apart from the permission to dispense fuel, so the person who dispenses is not the person who checks the tank')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions SET module_key = 'fuel', resource = 'dip', verb = 'RECORD', sensitivity = 'SENSITIVE', requires_second_person = false, grantable_by = 'ADMIN'
 WHERE name = 'FUEL_DIP_RECORD';

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, dip.id
  FROM role_permissions rp
  JOIN permissions ops ON ops.id = rp.permission_id AND ops.name = 'FUEL_OPERATIONS_MANAGE'
  CROSS JOIN permissions dip
 WHERE dip.name = 'FUEL_DIP_RECORD'
   AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = dip.id);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
 WHERE r.name = 'ADMIN' AND p.name = 'FUEL_DIP_RECORD'
   AND NOT EXISTS (SELECT 1 FROM role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

-- Who actually saved the reading. read_by stays what the operator typed (a name on the tank, a shift); this is the login.
ALTER TABLE fuel_dip_readings ADD COLUMN IF NOT EXISTS recorded_by UUID;
