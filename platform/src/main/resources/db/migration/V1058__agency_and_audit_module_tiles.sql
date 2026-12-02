-- Recruitment Agency, Booking Agency and Internal Audit never showed on the HandyFlow home page.
-- The home page lists a module only when the tenant has an active tenant_modules row, and a row can only be made for a module
-- that is in module_catalogue. Recruitment Agency and Booking Agency were never put in the catalogue, and Internal Audit was
-- in the catalogue but only one tenant ever got a row (V301). Same gap as Payroll Bureau (V960). Repeatable.

-- 1) Catalogue (price 0 as for the other agency modules; setting the real price is a product decision).
INSERT INTO module_catalogue (key, name, description, monthly_price, icon, category, sort_order, is_active)
VALUES ('recruitmentagency', 'Recruitment Agency',
        'Recruitment agency practice: clients, requisitions, candidate pool, placements, guarantee tracking, fee invoicing and client portal.',
        0, 'UserSearch', 'HR', 216, true)
ON CONFLICT (key) DO NOTHING;

INSERT INTO module_catalogue (key, name, description, monthly_price, icon, category, sort_order, is_active)
VALUES ('bookingagency', 'Booking Agency',
        'Booking agency practice: resources, offerings, bookings, client invoicing and client portal.',
        0, 'CalendarClock', 'OPERATIONS', 217, true)
ON CONFLICT (key) DO NOTHING;

-- 2) A 60-day trial for every company already using each module, so its tile appears.
INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT p.tenant_id, 'recruitmentagency', 'TRIAL', NOW() + INTERVAL '60 days'
FROM reca_agency_profiles p WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = p.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;

INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT p.tenant_id, 'bookingagency', 'TRIAL', NOW() + INTERVAL '60 days'
FROM booka_agency_profiles p WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = p.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;

INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT DISTINCT u.tenant_id, 'internal-audit', 'TRIAL', NOW() + INTERVAL '60 days'
FROM audit_universe_entries u WHERE EXISTS (SELECT 1 FROM tenants t WHERE t.id = u.tenant_id)
ON CONFLICT (tenant_id, module_key) DO NOTHING;

-- 3) The demo company (as V301 did for Internal Audit) gets all three, so they can be opened and tried.
INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at)
SELECT t.id, k.module_key, 'TRIAL', NOW() + INTERVAL '60 days'
FROM tenants t CROSS JOIN (VALUES ('recruitmentagency'), ('bookingagency'), ('internal-audit')) AS k(module_key)
WHERE t.slug = 'zeta-earthmoving'
ON CONFLICT (tenant_id, module_key) DO NOTHING;
