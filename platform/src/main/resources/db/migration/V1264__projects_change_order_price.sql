-- V1264: what the client is charged for a change order (audit P1-1 / decision D7).
-- price_impact: empty on existing change orders, which then count as "price = cost" exactly as they were shown before.
-- default_markup_pct: a company's usual markup on cost, used to suggest the price on a new change order (0 = price equals cost).
ALTER TABLE change_orders ADD COLUMN IF NOT EXISTS price_impact NUMERIC(15,2);
ALTER TABLE project_settings ADD COLUMN IF NOT EXISTS default_markup_pct NUMERIC(6,2);
