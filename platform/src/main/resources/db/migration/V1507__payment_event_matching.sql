-- Payment events, matching (patch 1018). A stored event can now be MATCHED: one module said the payment reference is its own.
-- Matching records who owns the event and nothing more: no booking or payment is changed. The event itself stays unchangeable (the guard
-- trigger from V1504 does not list these columns, so they may change). Safe to run twice.
ALTER TABLE payment_events DROP CONSTRAINT IF EXISTS payment_events_handling_check;
ALTER TABLE payment_events DROP CONSTRAINT IF EXISTS chk_pev_handling;
ALTER TABLE payment_events ADD CONSTRAINT chk_pev_handling CHECK (handling IN ('RECEIVED', 'MATCHED', 'UNMATCHED', 'FAILED', 'CONTRADICTORY', 'DONE', 'IGNORED'));

ALTER TABLE payment_events ADD COLUMN IF NOT EXISTS matched_module VARCHAR(40) CHECK (matched_module IS NULL OR matched_module ~ '^[A-Z][A-Z0-9_]{1,39}$');
ALTER TABLE payment_events ADD COLUMN IF NOT EXISTS matched_at     TIMESTAMPTZ;
ALTER TABLE payment_events ADD COLUMN IF NOT EXISTS match_note     VARCHAR(200);
ALTER TABLE payment_events ADD COLUMN IF NOT EXISTS match_attempts SMALLINT NOT NULL DEFAULT 0 CHECK (match_attempts >= 0);

ALTER TABLE payment_events DROP CONSTRAINT IF EXISTS chk_pev_matched;
ALTER TABLE payment_events ADD CONSTRAINT chk_pev_matched CHECK (handling <> 'MATCHED' OR (matched_module IS NOT NULL AND matched_at IS NOT NULL));
