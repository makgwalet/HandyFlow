-- Sign-in pause platform limits (owner decision, 23 Dec 2026): the pause can no longer be switched off, and a company's own numbers
-- must stay inside platform limits: 3 to 10 wrong passwords, 5 to 1440 minutes. The server already brings any stored number inside
-- these limits when it uses it; this migration also brings the stored rows inside and keeps a history line for each one it changes
-- (action FLOOR, changed_by empty), then makes the database refuse numbers outside the limits. Safe to run twice.

ALTER TABLE login_lockout_settings_history DROP CONSTRAINT IF EXISTS login_lockout_settings_history_action_check;
ALTER TABLE login_lockout_settings_history DROP CONSTRAINT IF EXISTS chk_login_lockout_history_action;
ALTER TABLE login_lockout_settings_history ALTER COLUMN action TYPE VARCHAR(10);
ALTER TABLE login_lockout_settings_history ADD CONSTRAINT chk_login_lockout_history_action CHECK (action IN ('SET','DEFAULTS','FLOOR'));

INSERT INTO login_lockout_settings_history (tenant_id, action, old_attempts, old_minutes, new_attempts, new_minutes, reason, changed_by)
SELECT tenant_id, 'FLOOR', max_attempts, minutes,
       CASE WHEN max_attempts < 3 THEN 5 ELSE LEAST(max_attempts, 10) END,
       GREATEST(5, minutes),
       'Brought inside the platform limits (the sign-in pause cannot be off; 3 to 10 wrong passwords; 5 to 1440 minutes)', NULL
  FROM login_lockout_settings
 WHERE max_attempts < 3 OR max_attempts > 10 OR minutes < 5;

UPDATE login_lockout_settings
   SET max_attempts = CASE WHEN max_attempts < 3 THEN 5 ELSE LEAST(max_attempts, 10) END,
       minutes = GREATEST(5, minutes)
 WHERE max_attempts < 3 OR max_attempts > 10 OR minutes < 5;

ALTER TABLE login_lockout_settings DROP CONSTRAINT IF EXISTS login_lockout_settings_max_attempts_check;
ALTER TABLE login_lockout_settings DROP CONSTRAINT IF EXISTS login_lockout_settings_minutes_check;
ALTER TABLE login_lockout_settings DROP CONSTRAINT IF EXISTS chk_login_lockout_attempts;
ALTER TABLE login_lockout_settings DROP CONSTRAINT IF EXISTS chk_login_lockout_minutes;
ALTER TABLE login_lockout_settings ADD CONSTRAINT chk_login_lockout_attempts CHECK (max_attempts >= 3 AND max_attempts <= 10);
ALTER TABLE login_lockout_settings ADD CONSTRAINT chk_login_lockout_minutes CHECK (minutes >= 5 AND minutes <= 1440);
