-- Desk entitlements on the shared usage structure (V594/V597): same tiers (tenants.usage_tier), same append-only
-- usage_events, same usage_limits. Nothing is switched on: enforcement stays off until the owner approves a rollout.
--
-- COUNTING RULE for tickets: a ticket counts once, when it is created, in the South African month it was created in.
-- Updates, status changes, replies, internal notes and reopening never count. A follow-up ticket is a new ticket and counts.
-- Deleting, merging or closing a ticket later does not give the count back (usage_events is append-only). Desk has no
-- draft, spam or test marker, so there is nothing to exclude.

CREATE OR REPLACE FUNCTION usage_count_desk_ticket() RETURNS trigger AS $$
BEGIN
    INSERT INTO usage_events (tenant_id, metric, period, source_id)
    VALUES (NEW.tenant_id, 'DESK_TICKETS', to_char(timezone('Africa/Johannesburg', now()), 'YYYY-MM'), NEW.id)
    ON CONFLICT (tenant_id, metric, source_id) DO NOTHING;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_desk_tickets_count ON desk_tickets;
CREATE TRIGGER trg_desk_tickets_count AFTER INSERT ON desk_tickets
    FOR EACH ROW EXECUTE FUNCTION usage_count_desk_ticket();

INSERT INTO usage_events (tenant_id, metric, period, source_id, occurred_at)
SELECT tenant_id, 'DESK_TICKETS', to_char(timezone('Africa/Johannesburg', created_at), 'YYYY-MM'), id, created_at
  FROM desk_tickets
ON CONFLICT (tenant_id, metric, source_id) DO NOTHING;

-- PROVISIONAL limits. These numbers are placeholders chosen only so that warnings can be seen and tested; the owner has
-- not approved Desk limits or prices. They are marked provisional, nothing is enforced, and they are to be replaced by a
-- new version row once approved. Enterprise is negotiated, so it has no row (no limit).
--   DESK_AGENTS       people who can work tickets (hold DESK_MANAGE or DESK_ADMIN)
--   DESK_TICKETS      tickets created in the month
--   DESK_STORAGE_MB   ticket file storage
--   DESK_KB_ARTICLES  knowledge articles that are not archived (optional meter)
INSERT INTO usage_limits (tier, metric, version, limit_value, provisional, effective_from) VALUES
    ('STARTER',  'DESK_AGENTS',        1,     3, TRUE, DATE '2026-12-02'),
    ('GROWTH',   'DESK_AGENTS',        1,    10, TRUE, DATE '2026-12-02'),
    ('BUSINESS', 'DESK_AGENTS',        1,    30, TRUE, DATE '2026-12-02'),
    ('STARTER',  'DESK_TICKETS',       1,   200, TRUE, DATE '2026-12-02'),
    ('GROWTH',   'DESK_TICKETS',       1,  1000, TRUE, DATE '2026-12-02'),
    ('BUSINESS', 'DESK_TICKETS',       1,  5000, TRUE, DATE '2026-12-02'),
    ('STARTER',  'DESK_STORAGE_MB',    1,  1024, TRUE, DATE '2026-12-02'),
    ('GROWTH',   'DESK_STORAGE_MB',    1,  5120, TRUE, DATE '2026-12-02'),
    ('BUSINESS', 'DESK_STORAGE_MB',    1, 20480, TRUE, DATE '2026-12-02'),
    ('STARTER',  'DESK_KB_ARTICLES',   1,    50, TRUE, DATE '2026-12-02'),
    ('GROWTH',   'DESK_KB_ARTICLES',   1,   250, TRUE, DATE '2026-12-02'),
    ('BUSINESS', 'DESK_KB_ARTICLES',   1,  1000, TRUE, DATE '2026-12-02')
ON CONFLICT (tier, metric, version) DO NOTHING;

-- Which capabilities each tier includes. A business with no tier is unrestricted (nothing is guessed). PROVISIONAL, subject
-- to final pricing approval. The four features below are not built yet; this only records which tier will carry them.
CREATE TABLE IF NOT EXISTS tier_features (
    tier         VARCHAR(20) NOT NULL,
    feature_key  VARCHAR(40) NOT NULL,
    provisional  BOOLEAN     NOT NULL DEFAULT TRUE,
    PRIMARY KEY (tier, feature_key)
);
INSERT INTO tier_features (tier, feature_key) VALUES
    ('BUSINESS',   'DESK_MAJOR_INCIDENT'),
    ('ENTERPRISE', 'DESK_MAJOR_INCIDENT'),
    ('BUSINESS',   'DESK_ADVANCED_AUTOMATION'),
    ('ENTERPRISE', 'DESK_ADVANCED_AUTOMATION'),
    ('ENTERPRISE', 'DESK_CHANGE_MANAGEMENT'),
    ('ENTERPRISE', 'DESK_ENTERPRISE_REPORTING')
ON CONFLICT (tier, feature_key) DO NOTHING;

-- The same four tiers in the module tier book (V638) so a Desk price can be attached later. No prices are seeded.
INSERT INTO module_tiers (module_key, tier_code, name, sort_order) VALUES
    ('desk', 'STARTER',    'Starter',    10),
    ('desk', 'GROWTH',     'Growth',     20),
    ('desk', 'BUSINESS',   'Business',   30),
    ('desk', 'ENTERPRISE', 'Enterprise', 40)
ON CONFLICT (module_key, tier_code) DO NOTHING;
