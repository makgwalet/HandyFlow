-- FLEET-04: narrower Fleet write permissions that sit alongside FLEET_MANAGE.
-- FLEET_MANAGE still works everywhere it did, so every existing role keeps exactly the access it had.
-- A tenant can now build a role such as "driver" (FLEET_READ + FLEET_TRIP_RECORD + FLEET_FUEL_RECORD + FLEET_INSPECTION_PERFORM + FLEET_DEFECT_MANAGE)
-- or "workshop foreman" (FLEET_READ + FLEET_WORKSHOP_MANAGE) without handing out the whole of Fleet management.
-- A narrow role also needs FLEET_READ to see the vehicles it works on.
-- Only ADMIN is given the new permissions here.
INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'FLEET_VEHICLE_MANAGE', 'Register and edit vehicles, assets, documents and insurance; change status and assign drivers'),
    (gen_random_uuid(), 'FLEET_DRIVER_MANAGE', 'Register and edit drivers and their documents'),
    (gen_random_uuid(), 'FLEET_TRIP_RECORD', 'Start and end trips in the logbook'),
    (gen_random_uuid(), 'FLEET_FUEL_RECORD', 'Record fuel fill-ups'),
    (gen_random_uuid(), 'FLEET_INSPECTION_PERFORM', 'Carry out and sign vehicle inspections'),
    (gen_random_uuid(), 'FLEET_DEFECT_MANAGE', 'Report defects and move them through to resolved or dismissed'),
    (gen_random_uuid(), 'FLEET_WORKSHOP_MANAGE', 'Manage work orders, technicians and service records'),
    (gen_random_uuid(), 'FLEET_INCIDENT_MANAGE', 'Report and manage accident cases, claims and evidence'),
    (gen_random_uuid(), 'FLEET_TYRE_BATTERY_MANAGE', 'Manage tyres and batteries')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions SET module_key = 'fleet', resource = 'vehicle', verb = 'MANAGE', sensitivity = 'SENSITIVE', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_VEHICLE_MANAGE';
UPDATE permissions SET module_key = 'fleet', resource = 'driver', verb = 'MANAGE', sensitivity = 'SENSITIVE', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_DRIVER_MANAGE';
UPDATE permissions SET module_key = 'fleet', resource = 'trip', verb = 'RECORD', sensitivity = 'NORMAL', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_TRIP_RECORD';
UPDATE permissions SET module_key = 'fleet', resource = 'fuel', verb = 'RECORD', sensitivity = 'NORMAL', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_FUEL_RECORD';
UPDATE permissions SET module_key = 'fleet', resource = 'inspection', verb = 'PERFORM', sensitivity = 'NORMAL', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_INSPECTION_PERFORM';
UPDATE permissions SET module_key = 'fleet', resource = 'defect', verb = 'MANAGE', sensitivity = 'NORMAL', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_DEFECT_MANAGE';
UPDATE permissions SET module_key = 'fleet', resource = 'workshop', verb = 'MANAGE', sensitivity = 'FINANCIAL', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_WORKSHOP_MANAGE';
UPDATE permissions SET module_key = 'fleet', resource = 'incident', verb = 'MANAGE', sensitivity = 'SENSITIVE', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_INCIDENT_MANAGE';
UPDATE permissions SET module_key = 'fleet', resource = 'tyre_battery', verb = 'MANAGE', sensitivity = 'NORMAL', requires_second_person = false, grantable_by = 'ADMIN' WHERE name = 'FLEET_TYRE_BATTERY_MANAGE';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN' AND p.name IN ('FLEET_VEHICLE_MANAGE','FLEET_DRIVER_MANAGE','FLEET_TRIP_RECORD','FLEET_FUEL_RECORD','FLEET_INSPECTION_PERFORM','FLEET_DEFECT_MANAGE','FLEET_WORKSHOP_MANAGE','FLEET_INCIDENT_MANAGE','FLEET_TYRE_BATTERY_MANAGE')
  AND NOT EXISTS (SELECT 1 FROM role_permissions rp WHERE rp.role_id = r.id AND rp.permission_id = p.id);
