-- V1174: revised proposed Bookkeeping tiers (Solo, Practice, Firm, Enterprise) replacing the first proposal in V1173.
-- Limits become INCLUDED allowances with a price for each extra client or user. Prices stay PROPOSED and UNAPPROVED; nothing bills and nothing is enforced.
-- The first proposal's Starter, Growth and Business tiers are switched off (not deleted, in case one was ever assigned); their unapproved prices and limits are removed.

ALTER TABLE bk_tier_limits ADD COLUMN IF NOT EXISTS extra_unit_price NUMERIC(10,2) CHECK (extra_unit_price IS NULL OR extra_unit_price >= 0);

UPDATE module_tiers SET active = FALSE WHERE module_key = 'bookkeeping' AND tier_code IN ('STARTER', 'GROWTH', 'BUSINESS');
DELETE FROM bk_tier_limits WHERE tier_code IN ('STARTER', 'GROWTH', 'BUSINESS');
DELETE FROM module_tier_prices WHERE module_key = 'bookkeeping' AND tier_code IN ('STARTER', 'GROWTH', 'BUSINESS') AND approved = FALSE;

INSERT INTO module_tiers (module_key, tier_code, name, sort_order) VALUES
    ('bookkeeping', 'PRACTICE', 'Practice', 20),
    ('bookkeeping', 'FIRM',     'Firm',     30)
ON CONFLICT (module_key, tier_code) DO NOTHING;
UPDATE module_tiers SET sort_order = 40 WHERE module_key = 'bookkeeping' AND tier_code = 'ENTERPRISE';

-- Prices, monthly, excluding VAT. Only unapproved rows are changed; an approved price is never rewritten.
UPDATE module_tier_prices SET amount = 449.00, note = 'Proposed price, excl. VAT (revised tier table). Not approved.'
 WHERE module_key = 'bookkeeping' AND tier_code = 'SOLO' AND billing_period = 'MONTHLY' AND approved = FALSE;
UPDATE module_tier_prices SET note = 'From R9,500 a month, negotiated per business. Client bands from 800.'
 WHERE module_key = 'bookkeeping' AND tier_code = 'ENTERPRISE' AND billing_period = 'MONTHLY' AND approved = FALSE;
INSERT INTO module_tier_prices (module_key, tier_code, billing_period, amount, effective_from, note) VALUES
    ('bookkeeping', 'PRACTICE', 'MONTHLY', 1290.00, DATE '2026-12-09', 'Proposed price, excl. VAT (revised tier table). Not approved.'),
    ('bookkeeping', 'FIRM',     'MONTHLY', 3490.00, DATE '2026-12-09', 'Proposed price, excl. VAT (revised tier table). Not approved.')
ON CONFLICT (module_key, tier_code, billing_period, effective_from) DO NOTHING;

-- Included allowances (limit_value) and the price of each extra (extra_unit_price, excl. VAT, monthly). NULL limit = unlimited. NULL extra price = negotiated or included.
DELETE FROM bk_tier_limits WHERE tier_code IN ('SOLO', 'ENTERPRISE');
INSERT INTO bk_tier_limits (tier_code, limit_key, limit_value, extra_unit_price) VALUES
    ('SOLO',       'CLIENT_FILES',   15, 25.00), ('SOLO',       'USERS',   2, 149.00),
    ('PRACTICE',   'CLIENT_FILES',   60, 20.00), ('PRACTICE',   'USERS',   5, 149.00),
    ('FIRM',       'CLIENT_FILES',  250, 15.00), ('FIRM',       'USERS',  15, 129.00),
    ('ENTERPRISE', 'CLIENT_FILES', NULL,  NULL), ('ENTERPRISE', 'USERS', NULL,  NULL)
ON CONFLICT (tier_code, limit_key) DO UPDATE SET limit_value = EXCLUDED.limit_value, extra_unit_price = EXCLUDED.extra_unit_price;
