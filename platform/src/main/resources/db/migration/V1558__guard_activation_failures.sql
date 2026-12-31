-- A replacement guard phone was activated with a six-digit code alone. From now on the guard's own phone number or employee code goes with it, and wrong tries are counted here: after
-- five the code is dead and the supervisor issues a new one (docs/security/GUARD_DEVICE_ACTIVATION.md).
--
-- Way back (first go back to the code before this version):
--   ALTER TABLE guard_device_activation_codes DROP COLUMN failed_attempts, DROP COLUMN last_failed_at;
--   DELETE FROM flyway_schema_history WHERE version = '1558';

ALTER TABLE guard_device_activation_codes
    ADD COLUMN failed_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN last_failed_at  TIMESTAMPTZ;
COMMENT ON COLUMN guard_device_activation_codes.failed_attempts IS 'Wrong tries for this guard while the code was live. At five the code no longer works';
