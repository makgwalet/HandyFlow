-- The currency of a recurring invoice was made CHAR(3) in V71, while the code reads a VARCHAR. Hibernate checks this at the start and refuses,
-- so a database built from the migrations could not start. Changes nothing where the column is a VARCHAR already. No value changes.
--
-- Rollback:
--   ALTER TABLE recurring_schedules ALTER COLUMN currency TYPE CHAR(3);
--   DELETE FROM flyway_schema_history WHERE version = '1559';
ALTER TABLE recurring_schedules ALTER COLUMN currency TYPE VARCHAR(3);
