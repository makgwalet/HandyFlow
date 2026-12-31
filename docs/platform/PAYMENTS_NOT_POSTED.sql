-- Payments that never reached the ledger: Bookkeeping, Training Provider, Warehousing and Collections Agency. READS ONLY. It posts nothing and changes nothing.
-- Run it after V1555, over all companies, in any SQL window. Each of the four queries stands alone.
--
-- What was wrong: the invoice was posted to debtors (1100), the payment never was. So debtors stay too high and the bank too low, unless somebody booked the money by hand.
--
-- The report looks for that. A journal that no module made, with money into a bank account, is compared with each paid invoice:
--   NOT BOOKED                 nothing found. Proposed: debit the bank, credit 1100
--   ALREADY RIGHT              one journal names the invoice, has the amount and credits 1100. Nothing to do
--   BOOKED TO ANOTHER ACCOUNT  one journal names the invoice and has the amount, but credits for example 4000, so the income is counted twice. Proposed: debit that account, credit 1100
--   CHECK FIRST                only the amount fits, or there is more than one journal. A person must look. Not in the proposal
-- It cannot see a bank statement line that nobody has booked yet. After the correcting journal is posted, match such a line to that journal; do not book it again.
--
-- To use the proposal (3): a bookkeeper checks it, replaces BANK by the right account and captures it in Accounting. A second person posts it there. Do it once: the report shows the same
-- lines again afterwards. Collections Agency is in 1 and 2 but not in 3, until it is decided how commission that was kept back is booked.

-- 1. The debtors balance of each module: what the ledger says and what the open invoices say
WITH invoices AS (
    SELECT 'bookkeeping' AS module, tenant_id, id, invoice_number, issue_date AS day, status, total, amount_paid AS paid, status <> 'VOID' AS owed FROM bk_invoices
    UNION ALL SELECT 'trainingprovider', tenant_id, id, invoice_number, issue_date, status, total, amount_paid, true FROM trainprov_invoices
    UNION ALL SELECT 'warehousing', tenant_id, id, invoice_number, invoice_date, status, total, amount_paid, status NOT IN ('DRAFT', 'REJECTED') FROM whse_billing_invoices
    UNION ALL SELECT 'collectionsagency', tenant_id, id, invoice_number, invoice_date, status, total, amount_paid, true FROM collagency_commission_invoices
), sent_to_ledger AS (
    -- Payments that HandyFlow posts by itself (or that are in posting problems). They are not history.
    SELECT invoice_id, sum(amount) AS amount FROM (
        SELECT invoice_id, amount FROM bk_invoice_payments WHERE to_ledger AND reversed_at IS NULL
        UNION ALL SELECT invoice_id, amount FROM trainprov_invoice_payments WHERE to_ledger AND reversed_at IS NULL
        UNION ALL SELECT invoice_id, amount FROM whse_invoice_payments WHERE to_ledger AND reversed_at IS NULL) p GROUP BY invoice_id
), i AS (
    SELECT i.*, i.paid - COALESCE(s.amount, 0) AS missing,
           EXISTS (SELECT 1 FROM acc_journal_entries e WHERE e.tenant_id = i.tenant_id AND e.status = 'POSTED' AND e.deleted_at IS NULL AND e.source_key = i.module || ':' || CASE i.module WHEN 'collectionsagency' THEN 'commission-invoice-issued' ELSE 'invoice-issued' END || ':' || i.id) AS in_ledger
      FROM invoices i LEFT JOIN sent_to_ledger s ON s.invoice_id = i.id WHERE i.owed
), by_hand AS (
    -- Money received that a person booked: a posted journal that no module made, with a debit on a bank account.
    SELECT e.tenant_id, e.id, e.entry_number, e.entry_date, concat_ws(' ', e.reference, e.description, string_agg(l.description, ' ')) AS words,
           sum(l.debit_amount) FILTER (WHERE a.account_code LIKE '10%' OR b.account_id IS NOT NULL) AS received,
           min(a.account_code || ' ' || a.account_name) FILTER (WHERE l.credit_amount > 0) AS other_side, count(*) FILTER (WHERE l.credit_amount > 0) AS credits
      FROM acc_journal_entries e JOIN acc_journal_lines l ON l.journal_entry_id = e.id JOIN acc_accounts a ON a.id = l.account_id
      LEFT JOIN (SELECT DISTINCT account_id FROM acc_bank_accounts WHERE account_id IS NOT NULL) b ON b.account_id = a.id
     WHERE e.status = 'POSTED' AND e.deleted_at IS NULL AND e.reverses_entry_id IS NULL AND e.source_key IS NULL
     GROUP BY e.id
), names AS (
    -- The journals that name an invoice. A number inside a longer number does not count.
    SELECT i.id AS invoice_id, h.id AS journal_id FROM i JOIN by_hand h ON h.tenant_id = i.tenant_id AND h.received > 0
     WHERE h.words ~* ('(^|[^a-z0-9])' || regexp_replace(i.invoice_number, '([^A-Za-z0-9])', '\\\1', 'g') || '($|[^a-z0-9])')
), matches AS (
    -- By name; or, for an invoice that no journal names, by amount among the journals that name no invoice.
    SELECT i.id AS invoice_id, h.*, n.journal_id IS NOT NULL AS named
      FROM i JOIN by_hand h ON h.tenant_id = i.tenant_id AND h.received > 0 LEFT JOIN names n ON n.invoice_id = i.id AND n.journal_id = h.id
     WHERE i.missing > 0 AND (n.journal_id IS NOT NULL
        OR h.received IN (i.missing, i.total) AND h.entry_date BETWEEN i.day AND i.day + 365 AND NOT EXISTS (SELECT 1 FROM names x WHERE x.invoice_id = i.id OR x.journal_id = h.id))
), judged AS (
    SELECT i.*, m.journals, m.other_side,
           CASE WHEN m.found IS NULL THEN 'NOT BOOKED'
                WHEN m.found = 1 AND m.named AND m.received = i.missing AND m.credits = 1 AND m.other_side LIKE '1100 %' THEN 'ALREADY RIGHT'
                WHEN m.found = 1 AND m.named AND m.received = i.missing AND m.credits = 1 THEN 'BOOKED TO ANOTHER ACCOUNT' ELSE 'CHECK FIRST' END AS finding
      FROM i LEFT JOIN (SELECT invoice_id, count(*) AS found, bool_and(named) AS named, sum(received) AS received, max(credits) AS credits, min(other_side) AS other_side,
                               string_agg(entry_number || ' of ' || entry_date || ' R' || received || ' to ' || other_side || CASE WHEN named THEN ', names the invoice' ELSE ', same amount' END, '; ' ORDER BY entry_date) AS journals
                          FROM matches GROUP BY invoice_id) m ON m.invoice_id = i.id
     WHERE i.missing > 0
)
SELECT t.name AS company, i.module, count(*) AS invoices, sum(i.total - i.paid) AS open_invoices,
       sum(CASE WHEN i.in_ledger THEN i.total ELSE 0 END) - sum(i.paid - i.missing) AS debtors_from_this_module,
       COALESCE(sum(i.missing) FILTER (WHERE i.missing > 0), 0) AS payments_not_posted,
       COALESCE(sum(j.missing) FILTER (WHERE j.finding = 'NOT BOOKED'), 0) AS not_booked, COALESCE(sum(j.missing) FILTER (WHERE j.finding = 'ALREADY RIGHT'), 0) AS already_right,
       COALESCE(sum(j.missing) FILTER (WHERE j.finding = 'BOOKED TO ANOTHER ACCOUNT'), 0) AS booked_to_another_account, COALESCE(sum(j.missing) FILTER (WHERE j.finding = 'CHECK FIRST'), 0) AS check_first
  FROM i JOIN tenants t ON t.id = i.tenant_id LEFT JOIN judged j ON j.id = i.id
 GROUP BY t.id, t.name, i.module ORDER BY t.name, i.module;

-- 2. The invoices behind it, with the journals that may be the same money
WITH invoices AS (
    SELECT 'bookkeeping' AS module, tenant_id, id, invoice_number, issue_date AS day, status, total, amount_paid AS paid, status <> 'VOID' AS owed FROM bk_invoices
    UNION ALL SELECT 'trainingprovider', tenant_id, id, invoice_number, issue_date, status, total, amount_paid, true FROM trainprov_invoices
    UNION ALL SELECT 'warehousing', tenant_id, id, invoice_number, invoice_date, status, total, amount_paid, status NOT IN ('DRAFT', 'REJECTED') FROM whse_billing_invoices
    UNION ALL SELECT 'collectionsagency', tenant_id, id, invoice_number, invoice_date, status, total, amount_paid, true FROM collagency_commission_invoices
), sent_to_ledger AS (
    -- Payments that HandyFlow posts by itself (or that are in posting problems). They are not history.
    SELECT invoice_id, sum(amount) AS amount FROM (
        SELECT invoice_id, amount FROM bk_invoice_payments WHERE to_ledger AND reversed_at IS NULL
        UNION ALL SELECT invoice_id, amount FROM trainprov_invoice_payments WHERE to_ledger AND reversed_at IS NULL
        UNION ALL SELECT invoice_id, amount FROM whse_invoice_payments WHERE to_ledger AND reversed_at IS NULL) p GROUP BY invoice_id
), i AS (
    SELECT i.*, i.paid - COALESCE(s.amount, 0) AS missing,
           EXISTS (SELECT 1 FROM acc_journal_entries e WHERE e.tenant_id = i.tenant_id AND e.status = 'POSTED' AND e.deleted_at IS NULL AND e.source_key = i.module || ':' || CASE i.module WHEN 'collectionsagency' THEN 'commission-invoice-issued' ELSE 'invoice-issued' END || ':' || i.id) AS in_ledger
      FROM invoices i LEFT JOIN sent_to_ledger s ON s.invoice_id = i.id WHERE i.owed
), by_hand AS (
    -- Money received that a person booked: a posted journal that no module made, with a debit on a bank account.
    SELECT e.tenant_id, e.id, e.entry_number, e.entry_date, concat_ws(' ', e.reference, e.description, string_agg(l.description, ' ')) AS words,
           sum(l.debit_amount) FILTER (WHERE a.account_code LIKE '10%' OR b.account_id IS NOT NULL) AS received,
           min(a.account_code || ' ' || a.account_name) FILTER (WHERE l.credit_amount > 0) AS other_side, count(*) FILTER (WHERE l.credit_amount > 0) AS credits
      FROM acc_journal_entries e JOIN acc_journal_lines l ON l.journal_entry_id = e.id JOIN acc_accounts a ON a.id = l.account_id
      LEFT JOIN (SELECT DISTINCT account_id FROM acc_bank_accounts WHERE account_id IS NOT NULL) b ON b.account_id = a.id
     WHERE e.status = 'POSTED' AND e.deleted_at IS NULL AND e.reverses_entry_id IS NULL AND e.source_key IS NULL
     GROUP BY e.id
), names AS (
    -- The journals that name an invoice. A number inside a longer number does not count.
    SELECT i.id AS invoice_id, h.id AS journal_id FROM i JOIN by_hand h ON h.tenant_id = i.tenant_id AND h.received > 0
     WHERE h.words ~* ('(^|[^a-z0-9])' || regexp_replace(i.invoice_number, '([^A-Za-z0-9])', '\\\1', 'g') || '($|[^a-z0-9])')
), matches AS (
    -- By name; or, for an invoice that no journal names, by amount among the journals that name no invoice.
    SELECT i.id AS invoice_id, h.*, n.journal_id IS NOT NULL AS named
      FROM i JOIN by_hand h ON h.tenant_id = i.tenant_id AND h.received > 0 LEFT JOIN names n ON n.invoice_id = i.id AND n.journal_id = h.id
     WHERE i.missing > 0 AND (n.journal_id IS NOT NULL
        OR h.received IN (i.missing, i.total) AND h.entry_date BETWEEN i.day AND i.day + 365 AND NOT EXISTS (SELECT 1 FROM names x WHERE x.invoice_id = i.id OR x.journal_id = h.id))
), judged AS (
    SELECT i.*, m.journals, m.other_side,
           CASE WHEN m.found IS NULL THEN 'NOT BOOKED'
                WHEN m.found = 1 AND m.named AND m.received = i.missing AND m.credits = 1 AND m.other_side LIKE '1100 %' THEN 'ALREADY RIGHT'
                WHEN m.found = 1 AND m.named AND m.received = i.missing AND m.credits = 1 THEN 'BOOKED TO ANOTHER ACCOUNT' ELSE 'CHECK FIRST' END AS finding
      FROM i LEFT JOIN (SELECT invoice_id, count(*) AS found, bool_and(named) AS named, sum(received) AS received, max(credits) AS credits, min(other_side) AS other_side,
                               string_agg(entry_number || ' of ' || entry_date || ' R' || received || ' to ' || other_side || CASE WHEN named THEN ', names the invoice' ELSE ', same amount' END, '; ' ORDER BY entry_date) AS journals
                          FROM matches GROUP BY invoice_id) m ON m.invoice_id = i.id
     WHERE i.missing > 0
)
SELECT t.name AS company, j.module, j.invoice_number, j.day, j.status, j.total, j.paid, j.missing AS not_posted, j.finding, COALESCE(j.journals, '') AS journals_that_may_be_this_money
  FROM judged j JOIN tenants t ON t.id = j.tenant_id ORDER BY t.name, j.module, j.day, j.invoice_number;

-- 3. PROPOSED correcting journal for each company and module. Debits and credits are equal.
WITH invoices AS (
    SELECT 'bookkeeping' AS module, tenant_id, id, invoice_number, issue_date AS day, status, total, amount_paid AS paid, status <> 'VOID' AS owed FROM bk_invoices
    UNION ALL SELECT 'trainingprovider', tenant_id, id, invoice_number, issue_date, status, total, amount_paid, true FROM trainprov_invoices
    UNION ALL SELECT 'warehousing', tenant_id, id, invoice_number, invoice_date, status, total, amount_paid, status NOT IN ('DRAFT', 'REJECTED') FROM whse_billing_invoices
    UNION ALL SELECT 'collectionsagency', tenant_id, id, invoice_number, invoice_date, status, total, amount_paid, true FROM collagency_commission_invoices
), sent_to_ledger AS (
    -- Payments that HandyFlow posts by itself (or that are in posting problems). They are not history.
    SELECT invoice_id, sum(amount) AS amount FROM (
        SELECT invoice_id, amount FROM bk_invoice_payments WHERE to_ledger AND reversed_at IS NULL
        UNION ALL SELECT invoice_id, amount FROM trainprov_invoice_payments WHERE to_ledger AND reversed_at IS NULL
        UNION ALL SELECT invoice_id, amount FROM whse_invoice_payments WHERE to_ledger AND reversed_at IS NULL) p GROUP BY invoice_id
), i AS (
    SELECT i.*, i.paid - COALESCE(s.amount, 0) AS missing,
           EXISTS (SELECT 1 FROM acc_journal_entries e WHERE e.tenant_id = i.tenant_id AND e.status = 'POSTED' AND e.deleted_at IS NULL AND e.source_key = i.module || ':' || CASE i.module WHEN 'collectionsagency' THEN 'commission-invoice-issued' ELSE 'invoice-issued' END || ':' || i.id) AS in_ledger
      FROM invoices i LEFT JOIN sent_to_ledger s ON s.invoice_id = i.id WHERE i.owed
), by_hand AS (
    -- Money received that a person booked: a posted journal that no module made, with a debit on a bank account.
    SELECT e.tenant_id, e.id, e.entry_number, e.entry_date, concat_ws(' ', e.reference, e.description, string_agg(l.description, ' ')) AS words,
           sum(l.debit_amount) FILTER (WHERE a.account_code LIKE '10%' OR b.account_id IS NOT NULL) AS received,
           min(a.account_code || ' ' || a.account_name) FILTER (WHERE l.credit_amount > 0) AS other_side, count(*) FILTER (WHERE l.credit_amount > 0) AS credits
      FROM acc_journal_entries e JOIN acc_journal_lines l ON l.journal_entry_id = e.id JOIN acc_accounts a ON a.id = l.account_id
      LEFT JOIN (SELECT DISTINCT account_id FROM acc_bank_accounts WHERE account_id IS NOT NULL) b ON b.account_id = a.id
     WHERE e.status = 'POSTED' AND e.deleted_at IS NULL AND e.reverses_entry_id IS NULL AND e.source_key IS NULL
     GROUP BY e.id
), names AS (
    -- The journals that name an invoice. A number inside a longer number does not count.
    SELECT i.id AS invoice_id, h.id AS journal_id FROM i JOIN by_hand h ON h.tenant_id = i.tenant_id AND h.received > 0
     WHERE h.words ~* ('(^|[^a-z0-9])' || regexp_replace(i.invoice_number, '([^A-Za-z0-9])', '\\\1', 'g') || '($|[^a-z0-9])')
), matches AS (
    -- By name; or, for an invoice that no journal names, by amount among the journals that name no invoice.
    SELECT i.id AS invoice_id, h.*, n.journal_id IS NOT NULL AS named
      FROM i JOIN by_hand h ON h.tenant_id = i.tenant_id AND h.received > 0 LEFT JOIN names n ON n.invoice_id = i.id AND n.journal_id = h.id
     WHERE i.missing > 0 AND (n.journal_id IS NOT NULL
        OR h.received IN (i.missing, i.total) AND h.entry_date BETWEEN i.day AND i.day + 365 AND NOT EXISTS (SELECT 1 FROM names x WHERE x.invoice_id = i.id OR x.journal_id = h.id))
), judged AS (
    SELECT i.*, m.journals, m.other_side,
           CASE WHEN m.found IS NULL THEN 'NOT BOOKED'
                WHEN m.found = 1 AND m.named AND m.received = i.missing AND m.credits = 1 AND m.other_side LIKE '1100 %' THEN 'ALREADY RIGHT'
                WHEN m.found = 1 AND m.named AND m.received = i.missing AND m.credits = 1 THEN 'BOOKED TO ANOTHER ACCOUNT' ELSE 'CHECK FIRST' END AS finding
      FROM i LEFT JOIN (SELECT invoice_id, count(*) AS found, bool_and(named) AS named, sum(received) AS received, max(credits) AS credits, min(other_side) AS other_side,
                               string_agg(entry_number || ' of ' || entry_date || ' R' || received || ' to ' || other_side || CASE WHEN named THEN ', names the invoice' ELSE ', same amount' END, '; ' ORDER BY entry_date) AS journals
                          FROM matches GROUP BY invoice_id) m ON m.invoice_id = i.id
     WHERE i.missing > 0
)
SELECT t.name AS company, l.module, l.account, CASE WHEN sum(l.amount) > 0 THEN sum(l.amount) END AS debit, CASE WHEN sum(l.amount) < 0 THEN -sum(l.amount) END AS credit
  FROM (SELECT tenant_id, module, CASE finding WHEN 'NOT BOOKED' THEN 'BANK: the account that received the money' ELSE other_side END AS account, missing AS amount
          FROM judged WHERE finding IN ('NOT BOOKED', 'BOOKED TO ANOTHER ACCOUNT') AND module <> 'collectionsagency' AND in_ledger
        UNION ALL SELECT tenant_id, module, '1100 Accounts Receivable', -missing FROM judged WHERE finding IN ('NOT BOOKED', 'BOOKED TO ANOTHER ACCOUNT') AND module <> 'collectionsagency' AND in_ledger) l
  JOIN tenants t ON t.id = l.tenant_id GROUP BY t.id, t.name, l.module, l.account ORDER BY t.name, l.module, debit NULLS LAST;

-- 4. Invoices that are not in the ledger themselves. Look at these before 3: without the invoice, its payment must not be booked against debtors either.
WITH invoices AS (
    SELECT 'bookkeeping' AS module, tenant_id, id, invoice_number, issue_date AS day, status, total, amount_paid AS paid, status <> 'VOID' AS owed FROM bk_invoices
    UNION ALL SELECT 'trainingprovider', tenant_id, id, invoice_number, issue_date, status, total, amount_paid, true FROM trainprov_invoices
    UNION ALL SELECT 'warehousing', tenant_id, id, invoice_number, invoice_date, status, total, amount_paid, status NOT IN ('DRAFT', 'REJECTED') FROM whse_billing_invoices
    UNION ALL SELECT 'collectionsagency', tenant_id, id, invoice_number, invoice_date, status, total, amount_paid, true FROM collagency_commission_invoices
), sent_to_ledger AS (
    -- Payments that HandyFlow posts by itself (or that are in posting problems). They are not history.
    SELECT invoice_id, sum(amount) AS amount FROM (
        SELECT invoice_id, amount FROM bk_invoice_payments WHERE to_ledger AND reversed_at IS NULL
        UNION ALL SELECT invoice_id, amount FROM trainprov_invoice_payments WHERE to_ledger AND reversed_at IS NULL
        UNION ALL SELECT invoice_id, amount FROM whse_invoice_payments WHERE to_ledger AND reversed_at IS NULL) p GROUP BY invoice_id
), i AS (
    SELECT i.*, i.paid - COALESCE(s.amount, 0) AS missing,
           EXISTS (SELECT 1 FROM acc_journal_entries e WHERE e.tenant_id = i.tenant_id AND e.status = 'POSTED' AND e.deleted_at IS NULL AND e.source_key = i.module || ':' || CASE i.module WHEN 'collectionsagency' THEN 'commission-invoice-issued' ELSE 'invoice-issued' END || ':' || i.id) AS in_ledger
      FROM invoices i LEFT JOIN sent_to_ledger s ON s.invoice_id = i.id WHERE i.owed
)
SELECT t.name AS company, i.module, i.invoice_number, i.day, i.status, i.total, i.paid
  FROM i JOIN tenants t ON t.id = i.tenant_id WHERE NOT i.in_ledger AND i.total > 0 ORDER BY t.name, i.module, i.day;
