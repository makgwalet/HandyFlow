-- No module is offered at R0 unless that was decided. Owner decisions of 31 December 2026, docs/commercial/HANDYFLOW_COMMERCIAL_PRICING_V2.md.
-- 1) Ten modules without a price are no longer offered: not in the price list, not at sign-up, and they cannot be added. This is about selling only. Companies that have one keep
--    it, a trial runs to the date it was given, and nothing is deleted. tenant_modules, permissions, records and invoices are not touched.
-- 2) A sold module that is offered needs a price, or free_reason: why it is free on purpose. The database refuses anything else.
-- 3) External Audit is shown as Audit Readiness, Auditor Practice as Audit Firm. The keys stay.
-- 4) The pilot prices are recorded as proposals. Nothing is charged until a price is approved, and extra units are not counted yet.
--
-- Way back:
--   ALTER TABLE module_catalogue DROP CONSTRAINT ck_module_price_or_reason;
--   UPDATE module_catalogue m SET name = b.name, short_name = b.short_name, active = b.active, is_active = b.is_active, at_signup = b.at_signup, monthly_price = b.monthly_price
--     FROM module_catalogue_before_v1545 b WHERE b.key = m.key;
--   DELETE FROM module_tier_prices p WHERE p.note LIKE 'V1545%' AND NOT p.approved AND NOT EXISTS (SELECT 1 FROM tenant_module_subscriptions s WHERE s.price_id = p.id);
--   ALTER TABLE module_catalogue DROP COLUMN free_reason;
--   DROP TABLE module_catalogue_before_v1545;
--   DELETE FROM flyway_schema_history WHERE version = '1545';
--   (The tier names in module_tiers may stay: a tier without an approved price cannot be chosen.)

CREATE TABLE module_catalogue_before_v1545 AS SELECT key, name, short_name, monthly_price, active, is_active, at_signup FROM module_catalogue;
COMMENT ON TABLE module_catalogue_before_v1545 IS 'What V1545 changed, for the way back';

ALTER TABLE module_catalogue ADD COLUMN free_reason VARCHAR(300) CHECK (free_reason IS NULL OR btrim(free_reason) <> '');
COMMENT ON COLUMN module_catalogue.free_reason IS 'Why a sold module is free on purpose; empty: it is not. Set by a migration only, so that it is reviewed';

UPDATE module_catalogue SET is_active = FALSE, at_signup = FALSE
 WHERE key IN ('accountant', 'auditpractice', 'bookingagency', 'collectionsagency', 'debtcollection', 'externalaudit', 'internal-audit', 'legalcompliance', 'payrollbureau', 'recruitmentagency');

-- A module that was made by hand in the staff portal without a price. The old values are in the table above.
UPDATE module_catalogue SET is_active = FALSE, at_signup = FALSE WHERE kind = 'SOLD' AND active AND is_active AND monthly_price <= 0;

ALTER TABLE module_catalogue ADD CONSTRAINT ck_module_price_or_reason CHECK (kind <> 'SOLD' OR NOT (active AND is_active) OR monthly_price > 0 OR free_reason IS NOT NULL);

UPDATE module_catalogue SET name = 'Audit Readiness', short_name = 'Audit Readiness' WHERE key = 'externalaudit';
UPDATE module_catalogue SET name = 'Audit Firm', short_name = 'Audit Firm' WHERE key = 'auditpractice';

INSERT INTO module_tiers (module_key, tier_code, name, sort_order)
SELECT m, t.code, t.name, t.sort FROM unnest(ARRAY['externalaudit', 'accountant', 'auditpractice', 'bookingagency', 'collectionsagency', 'debtcollection', 'legalcompliance', 'payrollbureau', 'recruitmentagency']) AS m
 CROSS JOIN (VALUES ('ENTRY', 'Entry', 10), ('GROWTH', 'Growth', 20), ('BUSINESS', 'Business', 30), ('ENTERPRISE', 'Enterprise', 40)) AS t (code, name, sort)
ON CONFLICT (module_key, tier_code) DO NOTHING;

-- Excluding VAT, a month. No amount: agreed with each customer. No unit price: one more means the next tier. Older proposals stay; the later date goes first.
INSERT INTO module_tier_prices (module_key, tier_code, billing_period, amount, unit_name, units_included, unit_amount, effective_from, note)
SELECT v.module_key, v.tier_code, 'MONTHLY', v.amount, v.unit_name, v.included, v.unit_amount, DATE '2027-01-01', 'V1545 pilot price, not approved' || COALESCE('. ' || v.about, '')
  FROM (VALUES
    ('internal-audit',    'SOLO',         999.00, 'auditor',            2,  480.00, NULL),
    ('internal-audit',    'TEAM',        2299.00, 'auditor',            5,  390.00, NULL),
    ('internal-audit',    'PROFESSIONAL', 4999.00, 'auditor',          15,  320.00, NULL),
    ('internal-audit',    'BUSINESS',    8999.00, 'auditor',           30,    NULL, NULL),
    ('externalaudit',     'ENTRY',        490.00, 'audit in 12 months', 1,    NULL, NULL),
    ('externalaudit',     'GROWTH',      1490.00, 'audit in 12 months', 3,    NULL, NULL),
    ('externalaudit',     'BUSINESS',    3490.00, 'audit in 12 months', 10,   NULL, NULL),
    ('externalaudit',     'ENTERPRISE',     NULL, NULL,              NULL,    NULL, 'From R5,500'),
    ('accountant',        'ENTRY',        499.00, 'active client',     20,   20.00, NULL),
    ('accountant',        'GROWTH',      1190.00, 'active client',     75,   14.00, NULL),
    ('accountant',        'BUSINESS',    2990.00, 'active client',    300,   10.00, NULL),
    ('accountant',        'ENTERPRISE',     NULL, 'active client',    800,    NULL, 'From R7,900'),
    ('auditpractice',     'ENTRY',        990.00, 'practitioner',       2,  480.00, NULL),
    ('auditpractice',     'GROWTH',      2290.00, 'practitioner',       5,  390.00, NULL),
    ('auditpractice',     'BUSINESS',    5490.00, 'practitioner',      15,  320.00, NULL),
    ('auditpractice',     'ENTERPRISE',     NULL, 'practitioner',      40,    NULL, 'From R11,900'),
    ('bookingagency',     'ENTRY',        590.00, 'active client',     10,   55.00, NULL),
    ('bookingagency',     'GROWTH',      1490.00, 'active client',     30,   49.00, NULL),
    ('bookingagency',     'BUSINESS',    3990.00, 'active client',    100,   39.00, NULL),
    ('bookingagency',     'ENTERPRISE',     NULL, 'active client',    300,    NULL, 'From R9,900'),
    ('collectionsagency', 'ENTRY',        890.00, 'collector',          2,  390.00, NULL),
    ('collectionsagency', 'GROWTH',      2490.00, 'collector',          8,  290.00, NULL),
    ('collectionsagency', 'BUSINESS',    5990.00, 'collector',         25,  240.00, NULL),
    ('collectionsagency', 'ENTERPRISE',     NULL, 'collector',         60,    NULL, 'From R13,900'),
    ('debtcollection',    'ENTRY',        299.00, 'managed case',      25,    9.00, NULL),
    ('debtcollection',    'GROWTH',       790.00, 'managed case',     150,    4.00, NULL),
    ('debtcollection',    'BUSINESS',    1990.00, 'managed case',     750,    2.00, NULL),
    ('debtcollection',    'ENTERPRISE',     NULL, 'managed case',    3000,    NULL, 'From R5,500'),
    ('legalcompliance',   'ENTRY',        299.00, 'legal entity',       1,  349.00, NULL),
    ('legalcompliance',   'GROWTH',       990.00, 'legal entity',       3,  290.00, NULL),
    ('legalcompliance',   'BUSINESS',    2990.00, 'legal entity',      10,  240.00, NULL),
    ('legalcompliance',   'ENTERPRISE',     NULL, 'legal entity',      30,    NULL, 'From R7,500'),
    ('payrollbureau',     'ENTRY',        490.00, 'employee paid',     30,   15.00, NULL),
    ('payrollbureau',     'GROWTH',      1490.00, 'employee paid',    120,   12.00, NULL),
    ('payrollbureau',     'BUSINESS',    4490.00, 'employee paid',    500,    9.00, NULL),
    ('payrollbureau',     'ENTERPRISE',     NULL, 'employee paid',   1500,    NULL, 'From R11,900'),
    ('recruitmentagency', 'ENTRY',        490.00, 'recruiter',          1,  390.00, NULL),
    ('recruitmentagency', 'GROWTH',      1690.00, 'recruiter',          5,  340.00, NULL),
    ('recruitmentagency', 'BUSINESS',    4490.00, 'recruiter',         15,  290.00, NULL),
    ('recruitmentagency', 'ENTERPRISE',     NULL, 'recruiter',         40,    NULL, 'From R10,900')
  ) AS v (module_key, tier_code, amount, unit_name, included, unit_amount, about)
ON CONFLICT (module_key, tier_code, billing_period, effective_from) DO NOTHING;
