-- A company keeps the price it has. When the catalogue price of a module goes up, every company that pays for the module gets a line here with its old price, without an end date.
-- An end date can only be written together with the notice that was sent (ck_price_hold_notice). Owner decision of 31 December 2026.
-- The line is made by the database, so it does not matter whether the price is changed in the staff portal, by a migration or by hand.
--
-- What a company pays: hf_module_price(company, module, day). The held price or the catalogue price, whichever is lower. The only place that decides it.
-- Companies on a tier are not here: their price was already kept as agreed (tenant_module_subscriptions.price_snapshot).
-- Trials are not here either: they pay nothing yet and see the price again before they choose.
--
-- Way back (the version before this one reads module_catalogue.monthly_price only, so check for open holds first: SELECT * FROM module_price_holds WHERE until_date IS NULL):
--   DROP TRIGGER trg_module_price_hold ON module_catalogue; DROP FUNCTION hf_hold_module_price(); DROP FUNCTION hf_module_price(uuid, varchar, date);
--   DELETE FROM hf_rls_tables WHERE table_name = 'module_price_holds'; DROP TABLE module_price_holds;
--   DELETE FROM flyway_schema_history WHERE version = '1546';

CREATE TABLE module_price_holds (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID NOT NULL REFERENCES tenants (id),
    module_key     VARCHAR(50) NOT NULL REFERENCES module_catalogue (key),
    price          NUMERIC(10,2) NOT NULL CHECK (price >= 0),
    from_date      DATE NOT NULL,
    until_date     DATE,
    ended          VARCHAR(10) CHECK (ended IN ('NOTICE', 'LEFT')),
    announced      NUMERIC(10,2),
    notice_sent_at TIMESTAMPTZ,
    notice_to      VARCHAR(255),
    notice_text    TEXT,
    notice_by      UUID,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_price_hold_period CHECK (until_date IS NULL OR until_date > from_date),
    CONSTRAINT ck_price_hold_notice CHECK ((until_date IS NULL AND ended IS NULL) OR ended = 'LEFT'
        OR (ended = 'NOTICE' AND until_date IS NOT NULL AND announced IS NOT NULL AND notice_sent_at IS NOT NULL AND notice_to IS NOT NULL AND notice_text IS NOT NULL AND notice_by IS NOT NULL))
);
COMMENT ON TABLE module_price_holds IS 'The old catalogue price that a company keeps, until a day it was told about in writing';
COMMENT ON COLUMN module_price_holds.until_date IS 'First day at the new price; empty: no end was announced';
COMMENT ON COLUMN module_price_holds.ended IS 'NOTICE: announced. LEFT: the company gave the module up and took it again later at the price of that day';
COMMENT ON COLUMN module_price_holds.announced IS 'The new price that the notice names, before VAT and discount';
CREATE UNIQUE INDEX ux_module_price_holds_open ON module_price_holds (tenant_id, module_key) WHERE until_date IS NULL;
CREATE INDEX idx_module_price_holds_module ON module_price_holds (module_key, tenant_id, from_date);

CREATE FUNCTION hf_module_price(company UUID, module VARCHAR, on_day DATE) RETURNS NUMERIC LANGUAGE sql STABLE AS $$
    SELECT LEAST(c.monthly_price, (SELECT h.price FROM module_price_holds h WHERE h.tenant_id = company AND h.module_key = module AND h.from_date <= on_day
                                      AND (h.until_date IS NULL OR h.until_date > on_day) ORDER BY h.from_date DESC LIMIT 1))
      FROM module_catalogue c WHERE c.key = module $$;
COMMENT ON FUNCTION hf_module_price(UUID, VARCHAR, DATE) IS 'What this company pays for a module without a tier, a month, before VAT and discount';

CREATE FUNCTION hf_hold_module_price() RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE today DATE := (now() AT TIME ZONE 'Africa/Johannesburg')::date;
BEGIN
    -- The catalogue was lower than the held price for a while, and this company paid the lower one: that is the price it has now.
    UPDATE module_price_holds SET price = OLD.monthly_price WHERE module_key = NEW.key AND until_date IS NULL AND price > OLD.monthly_price;
    -- With an end already announced, the new line begins on that day: the company was told about the old new price and not about this one.
    INSERT INTO module_price_holds (tenant_id, module_key, price, from_date)
    SELECT m.tenant_id, NEW.key, OLD.monthly_price, COALESCE((SELECT max(h.until_date) FROM module_price_holds h WHERE h.tenant_id = m.tenant_id AND h.module_key = NEW.key), DATE '2000-01-01')
      FROM tenant_modules m
     WHERE m.module_key = NEW.key AND (m.status = 'ACTIVE' OR (m.status = 'CANCELLED' AND m.access_until > now()))
       AND NOT EXISTS (SELECT 1 FROM module_price_holds h WHERE h.tenant_id = m.tenant_id AND h.module_key = NEW.key AND h.until_date IS NULL)
       AND NOT EXISTS (SELECT 1 FROM tenant_module_subscriptions s WHERE s.tenant_id = m.tenant_id AND s.module_key = NEW.key AND s.price_snapshot IS NOT NULL
                          AND s.effective_from <= today AND (s.effective_to IS NULL OR s.effective_to > today));
    RETURN NULL;
END $fn$;
CREATE TRIGGER trg_module_price_hold AFTER UPDATE OF monthly_price ON module_catalogue FOR EACH ROW
    WHEN (NEW.kind = 'SOLD' AND NEW.monthly_price > OLD.monthly_price) EXECUTE FUNCTION hf_hold_module_price();

INSERT INTO hf_rls_tables (table_name, module) VALUES ('module_price_holds', 'billing') ON CONFLICT DO NOTHING;
SELECT hf_rls_put('module_price_holds');
