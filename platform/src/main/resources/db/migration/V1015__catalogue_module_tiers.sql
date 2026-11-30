-- V1015: the four Catalogue tiers in the generic tier book (V638), so an administrator can assign them.
-- No prices are seeded. A tenant with no Catalogue tier keeps unlimited use, so nothing changes until a tier is assigned
-- and catalogue entitlement enforcement is switched on.
INSERT INTO module_tiers (module_key, tier_code, name, sort_order) VALUES
    ('catalogue', 'CORE',       'Core',       10),
    ('catalogue', 'GROWTH',     'Growth',     20),
    ('catalogue', 'BUSINESS',   'Business',   30),
    ('catalogue', 'ENTERPRISE', 'Enterprise', 40)
ON CONFLICT (module_key, tier_code) DO NOTHING;
