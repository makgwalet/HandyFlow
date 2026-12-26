-- Read-only. Run on a COPY of real data first. Changes nothing.
-- Answers: which zone is the database in, how many plain TIMESTAMP columns exist, and do recent values look like South African or UTC time.

SHOW timezone;                                   -- the session zone
SELECT now() AS now_with_zone, now()::timestamp AS now_plain, (now() AT TIME ZONE 'UTC') AS now_utc_plain;
SELECT name, setting FROM pg_settings WHERE name IN ('TimeZone', 'log_timezone');

-- How many plain (zone-less) timestamp columns, by table prefix.
SELECT split_part(table_name, '_', 1) AS prefix, count(*) AS plain_timestamp_columns
FROM information_schema.columns
WHERE table_schema = 'public' AND data_type = 'timestamp without time zone'
GROUP BY 1 ORDER BY 2 DESC LIMIT 20;

-- A true instant column next to a plain one: the two should differ by exactly the host offset (2 hours) if hosts are SAST.
-- Replace the table and columns below with any table that has both kinds, for example a table with created_at TIMESTAMPTZ and updated_at TIMESTAMP.
-- SELECT created_at, created_at AT TIME ZONE 'Africa/Johannesburg' AS as_sast_plain, updated_at FROM <table> ORDER BY created_at DESC LIMIT 10;

-- The newest plain values of audit-style tables compared with now(): a value a couple of hours AHEAD of now() in UTC means it was written as SAST.
-- SELECT max(created_at) AS newest_plain, now()::timestamp AS now_plain, (now() AT TIME ZONE 'UTC') AS now_utc_plain FROM <table with plain created_at>;
