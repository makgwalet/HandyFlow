-- Ledger integrity (audit section 2).
--
-- 1. Statement lines get a number the database hands out as they are entered. Lines on the same date used to have no
--    order beyond a timestamp, so the running balance could not be put in a fixed order.
-- 2. balance_after is rewritten in date order. It used to be the order the lines were keyed in, so a back-dated line left
--    every later balance wrong, and the reconciliation reads the last line's balance as the statement balance.
-- 3. Journals the system made were all typed MANUAL: invoices, and bookings made from a bank line. They get the type that
--    says what they are (INVOICE, BANK), so a tag rule on journal type matches the right journals.
--
-- Safe to run again: the column and index are guarded, and the updates only touch rows that differ.

ALTER TABLE acc_bank_transactions ADD COLUMN IF NOT EXISTS line_seq BIGINT GENERATED ALWAYS AS IDENTITY;

CREATE INDEX IF NOT EXISTS idx_acc_bank_tx_order
    ON acc_bank_transactions (bank_account_id, transaction_date, created_at, line_seq);

UPDATE acc_bank_transactions t SET balance_after = x.bal
  FROM (SELECT tx.id,
               ba.opening_balance + SUM(CASE WHEN tx.transaction_type = 'CREDIT' THEN tx.amount ELSE -tx.amount END)
                   OVER (PARTITION BY tx.bank_account_id
                         ORDER BY tx.transaction_date, tx.created_at, tx.line_seq
                         ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS bal
          FROM acc_bank_transactions tx
          JOIN acc_bank_accounts ba ON ba.id = tx.bank_account_id) x
 WHERE t.id = x.id AND t.balance_after IS DISTINCT FROM x.bal;

UPDATE acc_journal_entries
   SET entry_type = 'INVOICE'
 WHERE entry_type = 'MANUAL' AND source_key LIKE 'invoicing:invoice-issued:%';

UPDATE acc_journal_entries
   SET entry_type = 'BANK'
 WHERE entry_type = 'MANUAL'
   AND id IN (SELECT l.journal_entry_id
                FROM acc_bank_transactions t
                JOIN acc_journal_lines l ON l.id = t.journal_line_id
               WHERE t.reconcile_kind IN ('NEW_JOURNAL', 'RULE'));
