-- Signer reminders (how many were sent and when the last went) and the moment a signer ticked "I agree to sign electronically".
ALTER TABLE contract_parties ADD COLUMN IF NOT EXISTS reminders_sent INT NOT NULL DEFAULT 0;
ALTER TABLE contract_parties ADD COLUMN IF NOT EXISTS last_reminded_at TIMESTAMP;
ALTER TABLE contract_parties ADD COLUMN IF NOT EXISTS consent_at TIMESTAMP;
