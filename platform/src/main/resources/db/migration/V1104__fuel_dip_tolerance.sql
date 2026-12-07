-- E2: what counts as a normal difference between a dip and the book, and when a shortfall is serious enough for an SMS.
-- All four are optional. A company with none set behaves exactly as before (every shortfall alerts, including by SMS).
ALTER TABLE fuel_settings ADD COLUMN IF NOT EXISTS dip_tolerance_litres NUMERIC(14,3);
ALTER TABLE fuel_settings ADD COLUMN IF NOT EXISTS dip_tolerance_pct    NUMERIC(5,2);
ALTER TABLE fuel_settings ADD COLUMN IF NOT EXISTS dip_sms_litres       NUMERIC(14,3);
ALTER TABLE fuel_settings ADD COLUMN IF NOT EXISTS dip_sms_pct          NUMERIC(5,2);
