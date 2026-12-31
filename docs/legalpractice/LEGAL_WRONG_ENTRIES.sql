-- Legal Practice: the wrong entries of the past, for each company, and the journal that would correct them. READS ONLY. It posts nothing and changes nothing.
-- Each of the six queries stands alone and can be run before or after V1554, over all companies, in any SQL window.
--
-- What was wrong: a payment was posted as debit 1100, credit 4000. The bank was never debited, debtors went up when they should go down, and most of the VAT was counted as income.
--
-- To use the proposal (3): the firm's bookkeeper checks it, replaces each BANK line by the right bank account, and captures it in Accounting as a journal. Accounting then asks a second
-- person to post it. FIRST check these three with the accountant:
--   a. Is the money already in the bank ledger by hand or through a bank import? Then use the account it was booked against in place of the BANK line.
--   b. VAT of months whose return is already submitted: query 4. Correcting it is a decision for the accountant.
--   c. Do it once. After the journal is posted this report still shows the same lines, because the old journals stay where they are.

-- 1. One line for each company
WITH old_entries AS (
    -- The journals that Legal Practice made when a payment came in: debtors against income, for the money received.
    SELECT e.tenant_id, e.reference, sum(e.total_debit) AS posted,
           COALESCE(sum((SELECT sum(l.credit_amount) FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id WHERE l.journal_entry_id = e.id AND a.account_code = '2100')), 0) AS vat_posted
      FROM acc_journal_entries e
     WHERE e.status = 'POSTED' AND e.deleted_at IS NULL AND (e.source_key LIKE 'legalpractice:payment-revenue:%' OR e.source_key IS NULL AND e.reverses_entry_id IS NULL AND e.description LIKE 'Legal fees — %')
     GROUP BY e.tenant_id, e.reference
), wrong AS (
    SELECT i.tenant_id, i.id, i.invoice_number, i.issue_date, i.status, i.subtotal AS net, i.vat_amount AS vat, i.total_amount AS total, i.amount_paid AS paid,
           COALESCE((SELECT sum(t.amount) FROM lp_trust_transactions t WHERE t.invoice_id = i.id AND t.transaction_type = 'TRANSFER_TO_BUSINESS'), 0) AS from_trust,
           CASE WHEN i.status = 'WRITTEN_OFF' THEN i.total_amount - i.amount_paid ELSE 0 END AS written_off, COALESCE(o.posted, 0) AS posted, COALESCE(o.vat_posted, 0) AS vat_posted,
           (SELECT count(*) FROM lp_invoices x WHERE x.tenant_id = i.tenant_id AND x.invoice_number = i.invoice_number) AS same_number
      FROM lp_invoices i LEFT JOIN old_entries o ON o.tenant_id = i.tenant_id AND o.reference = i.invoice_number
     WHERE i.amount_paid > 0 AND NOT EXISTS (SELECT 1 FROM acc_journal_entries n WHERE n.tenant_id = i.tenant_id AND n.source_key = 'legalpractice:invoice-issued:' || i.id)
       /* left out: invoices that follow the new entries and whose first entry is still waiting */
       AND NOT EXISTS (SELECT 1 FROM acc_posting_failures f WHERE f.tenant_id = i.tenant_id AND f.source_key = 'legalpractice:invoice-issued:' || i.id AND f.status = 'OPEN')
)
SELECT t.name AS company, count(*) AS invoices, sum(w.paid) AS money_received, sum(w.posted) AS posted_as_income_and_debtors, sum(w.posted - (w.total - w.paid - w.written_off)) AS debtors_too_high,
       sum(w.posted - w.vat_posted - w.net) AS income_too_high, sum(w.vat - w.vat_posted) AS vat_missing, sum(w.paid) AS never_in_the_bank_ledger, count(*) FILTER (WHERE w.same_number > 1) AS check_by_hand
  FROM wrong w JOIN tenants t ON t.id = w.tenant_id GROUP BY t.id, t.name ORDER BY t.name;

-- 2. The invoices behind it
WITH old_entries AS (
    -- The journals that Legal Practice made when a payment came in: debtors against income, for the money received.
    SELECT e.tenant_id, e.reference, sum(e.total_debit) AS posted,
           COALESCE(sum((SELECT sum(l.credit_amount) FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id WHERE l.journal_entry_id = e.id AND a.account_code = '2100')), 0) AS vat_posted
      FROM acc_journal_entries e
     WHERE e.status = 'POSTED' AND e.deleted_at IS NULL AND (e.source_key LIKE 'legalpractice:payment-revenue:%' OR e.source_key IS NULL AND e.reverses_entry_id IS NULL AND e.description LIKE 'Legal fees — %')
     GROUP BY e.tenant_id, e.reference
), wrong AS (
    SELECT i.tenant_id, i.id, i.invoice_number, i.issue_date, i.status, i.subtotal AS net, i.vat_amount AS vat, i.total_amount AS total, i.amount_paid AS paid,
           COALESCE((SELECT sum(t.amount) FROM lp_trust_transactions t WHERE t.invoice_id = i.id AND t.transaction_type = 'TRANSFER_TO_BUSINESS'), 0) AS from_trust,
           CASE WHEN i.status = 'WRITTEN_OFF' THEN i.total_amount - i.amount_paid ELSE 0 END AS written_off, COALESCE(o.posted, 0) AS posted, COALESCE(o.vat_posted, 0) AS vat_posted,
           (SELECT count(*) FROM lp_invoices x WHERE x.tenant_id = i.tenant_id AND x.invoice_number = i.invoice_number) AS same_number
      FROM lp_invoices i LEFT JOIN old_entries o ON o.tenant_id = i.tenant_id AND o.reference = i.invoice_number
     WHERE i.amount_paid > 0 AND NOT EXISTS (SELECT 1 FROM acc_journal_entries n WHERE n.tenant_id = i.tenant_id AND n.source_key = 'legalpractice:invoice-issued:' || i.id)
       /* left out: invoices that follow the new entries and whose first entry is still waiting */
       AND NOT EXISTS (SELECT 1 FROM acc_posting_failures f WHERE f.tenant_id = i.tenant_id AND f.source_key = 'legalpractice:invoice-issued:' || i.id AND f.status = 'OPEN')
)
SELECT t.name AS company, w.invoice_number, w.issue_date, w.status, w.net, w.vat, w.total, w.paid, w.from_trust AS paid_from_trust, w.written_off, w.posted, w.vat_posted,
       CASE WHEN w.same_number > 1 THEN 'BY HAND: this number exists ' || w.same_number || ' times, so the old journals cannot be told apart'
            WHEN w.posted = 0 THEN 'nothing was posted' WHEN w.posted <> w.paid THEN 'the old journals do not add up to what was paid' ELSE '' END AS note
  FROM wrong w JOIN tenants t ON t.id = w.tenant_id ORDER BY t.name, w.issue_date, w.invoice_number;

-- 3. PROPOSED correcting journal for each company, without the invoices that need checking by hand. Debits and credits are equal.
WITH old_entries AS (
    -- The journals that Legal Practice made when a payment came in: debtors against income, for the money received.
    SELECT e.tenant_id, e.reference, sum(e.total_debit) AS posted,
           COALESCE(sum((SELECT sum(l.credit_amount) FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id WHERE l.journal_entry_id = e.id AND a.account_code = '2100')), 0) AS vat_posted
      FROM acc_journal_entries e
     WHERE e.status = 'POSTED' AND e.deleted_at IS NULL AND (e.source_key LIKE 'legalpractice:payment-revenue:%' OR e.source_key IS NULL AND e.reverses_entry_id IS NULL AND e.description LIKE 'Legal fees — %')
     GROUP BY e.tenant_id, e.reference
), wrong AS (
    SELECT i.tenant_id, i.id, i.invoice_number, i.issue_date, i.status, i.subtotal AS net, i.vat_amount AS vat, i.total_amount AS total, i.amount_paid AS paid,
           COALESCE((SELECT sum(t.amount) FROM lp_trust_transactions t WHERE t.invoice_id = i.id AND t.transaction_type = 'TRANSFER_TO_BUSINESS'), 0) AS from_trust,
           CASE WHEN i.status = 'WRITTEN_OFF' THEN i.total_amount - i.amount_paid ELSE 0 END AS written_off, COALESCE(o.posted, 0) AS posted, COALESCE(o.vat_posted, 0) AS vat_posted,
           (SELECT count(*) FROM lp_invoices x WHERE x.tenant_id = i.tenant_id AND x.invoice_number = i.invoice_number) AS same_number
      FROM lp_invoices i LEFT JOIN old_entries o ON o.tenant_id = i.tenant_id AND o.reference = i.invoice_number
     WHERE i.amount_paid > 0 AND NOT EXISTS (SELECT 1 FROM acc_journal_entries n WHERE n.tenant_id = i.tenant_id AND n.source_key = 'legalpractice:invoice-issued:' || i.id)
       /* left out: invoices that follow the new entries and whose first entry is still waiting */
       AND NOT EXISTS (SELECT 1 FROM acc_posting_failures f WHERE f.tenant_id = i.tenant_id AND f.source_key = 'legalpractice:invoice-issued:' || i.id AND f.status = 'OPEN')
), lines AS (
    SELECT w.*, l.sort, l.account, l.amount FROM wrong w CROSS JOIN LATERAL (VALUES
        (1, 'BANK: the account that received the clients'' payments', w.paid - w.from_trust), (2, 'BANK: the business account that received the money from trust', w.from_trust),
        (3, '1100 Debtors', w.total - w.paid - w.written_off - w.posted), (4, '5230 Bad debts', w.written_off),
        (5, '4000 Income', w.posted - w.vat_posted - w.net), (6, '2100 VAT output', w.vat_posted - w.vat)) l (sort, account, amount)
     WHERE w.same_number = 1
)
SELECT t.name AS company, l.account, CASE WHEN sum(l.amount) > 0 THEN sum(l.amount) END AS debit, CASE WHEN sum(l.amount) < 0 THEN -sum(l.amount) END AS credit
  FROM lines l JOIN tenants t ON t.id = l.tenant_id GROUP BY t.id, t.name, l.sort, l.account HAVING sum(l.amount) <> 0 ORDER BY t.name, l.sort;

-- 4. The VAT that is missing, by the month of the invoice
WITH old_entries AS (
    -- The journals that Legal Practice made when a payment came in: debtors against income, for the money received.
    SELECT e.tenant_id, e.reference, sum(e.total_debit) AS posted,
           COALESCE(sum((SELECT sum(l.credit_amount) FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id WHERE l.journal_entry_id = e.id AND a.account_code = '2100')), 0) AS vat_posted
      FROM acc_journal_entries e
     WHERE e.status = 'POSTED' AND e.deleted_at IS NULL AND (e.source_key LIKE 'legalpractice:payment-revenue:%' OR e.source_key IS NULL AND e.reverses_entry_id IS NULL AND e.description LIKE 'Legal fees — %')
     GROUP BY e.tenant_id, e.reference
), wrong AS (
    SELECT i.tenant_id, i.id, i.invoice_number, i.issue_date, i.status, i.subtotal AS net, i.vat_amount AS vat, i.total_amount AS total, i.amount_paid AS paid,
           COALESCE((SELECT sum(t.amount) FROM lp_trust_transactions t WHERE t.invoice_id = i.id AND t.transaction_type = 'TRANSFER_TO_BUSINESS'), 0) AS from_trust,
           CASE WHEN i.status = 'WRITTEN_OFF' THEN i.total_amount - i.amount_paid ELSE 0 END AS written_off, COALESCE(o.posted, 0) AS posted, COALESCE(o.vat_posted, 0) AS vat_posted,
           (SELECT count(*) FROM lp_invoices x WHERE x.tenant_id = i.tenant_id AND x.invoice_number = i.invoice_number) AS same_number
      FROM lp_invoices i LEFT JOIN old_entries o ON o.tenant_id = i.tenant_id AND o.reference = i.invoice_number
     WHERE i.amount_paid > 0 AND NOT EXISTS (SELECT 1 FROM acc_journal_entries n WHERE n.tenant_id = i.tenant_id AND n.source_key = 'legalpractice:invoice-issued:' || i.id)
       /* left out: invoices that follow the new entries and whose first entry is still waiting */
       AND NOT EXISTS (SELECT 1 FROM acc_posting_failures f WHERE f.tenant_id = i.tenant_id AND f.source_key = 'legalpractice:invoice-issued:' || i.id AND f.status = 'OPEN')
)
SELECT t.name AS company, to_char(w.issue_date, 'YYYY-MM') AS month, sum(w.vat) AS vat_on_invoices, sum(w.vat_posted) AS vat_posted, sum(w.vat - w.vat_posted) AS missing
  FROM wrong w JOIN tenants t ON t.id = w.tenant_id WHERE w.vat <> 0 GROUP BY t.id, t.name, 2 HAVING sum(w.vat - w.vat_posted) <> 0 ORDER BY t.name, 2;

-- 5. Written off without any payment. Nothing was posted, and it cannot be seen whether they were ever sent. If one was sent: debit 5230 total, credit 4000 net, credit 2100 VAT.
SELECT t.name AS company, i.invoice_number, i.issue_date, i.subtotal AS net, i.vat_amount AS vat, i.total_amount AS total
  FROM lp_invoices i JOIN tenants t ON t.id = i.tenant_id
 WHERE i.status = 'WRITTEN_OFF' AND i.amount_paid = 0 AND NOT EXISTS (SELECT 1 FROM acc_journal_entries n WHERE n.tenant_id = i.tenant_id AND n.source_key = 'legalpractice:invoice-issued:' || i.id)
 ORDER BY t.name, i.issue_date;

-- 6. Payroll Bureau: payments that never reached the ledger. The payment window did not ask for the bank account. For each: debit the bank that received it, credit 1100.
SELECT t.name AS company, n.invoice_number, max(p.paid_date) AS last_payment, sum(p.amount) AS paid, COALESCE(j.posted, 0) AS posted, sum(p.amount) - COALESCE(j.posted, 0) AS missing
  FROM pay_payments p JOIN pay_fee_notes n ON n.id = p.fee_note_id JOIN tenants t ON t.id = p.tenant_id
  LEFT JOIN LATERAL (SELECT sum(e.total_debit) AS posted FROM acc_journal_entries e WHERE e.tenant_id = p.tenant_id AND e.reference = n.invoice_number AND e.status = 'POSTED' AND e.deleted_at IS NULL
                        AND e.source_key LIKE 'payrollbureau:payment-received:%') j ON true
 GROUP BY t.id, t.name, n.id, n.invoice_number, j.posted HAVING sum(p.amount) <> COALESCE(j.posted, 0) ORDER BY t.name, n.invoice_number;
