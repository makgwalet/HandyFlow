-- Fee note money: what has been paid and credited is stored on the note, so "outstanding"
-- can mean the balance (total - paid - credited) everywhere, not the full total.
ALTER TABLE acc_fee_notes ADD COLUMN IF NOT EXISTS amount_paid     NUMERIC(15,2) NOT NULL DEFAULT 0;
ALTER TABLE acc_fee_notes ADD COLUMN IF NOT EXISTS credited_amount NUMERIC(15,2) NOT NULL DEFAULT 0;
ALTER TABLE acc_fee_notes ADD COLUMN IF NOT EXISTS cancelled_at    TIMESTAMP;
ALTER TABLE acc_fee_notes ADD COLUMN IF NOT EXISTS written_off_at  TIMESTAMP;
ALTER TABLE acc_fee_notes ADD COLUMN IF NOT EXISTS write_off_reason VARCHAR(500);
ALTER TABLE acc_fee_notes ADD COLUMN IF NOT EXISTS write_off_amount NUMERIC(15,2);

UPDATE acc_fee_notes f SET amount_paid = COALESCE(
    (SELECT SUM(p.amount) FROM acc_payments_received p WHERE p.fee_note_id = f.id), 0);

ALTER TABLE acc_fee_notes DROP CONSTRAINT IF EXISTS acc_fee_notes_status_check;
ALTER TABLE acc_fee_notes ADD CONSTRAINT acc_fee_notes_status_check
    CHECK (status IN ('DRAFT','SENT','PARTIAL','PAID','OVERDUE','WRITTEN_OFF','CANCELLED'));
ALTER TABLE acc_fee_notes ADD CONSTRAINT acc_fee_notes_money_check
    CHECK (amount_paid >= 0 AND credited_amount >= 0);
