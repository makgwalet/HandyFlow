-- Accounts Payable: what to look at before V1549 runs. Reads only; run it as it is in any SQL window, over all companies.
-- The first query must give no rows, or V1549 stops with the same list. The others are for information.

-- 1. The same number twice for one supplier, ignoring capitals and spaces. Change or cancel one of each.
SELECT t.name AS company, b.supplier_name, string_agg(b.bill_number || ' (' || b.status || ', ' || b.total_amount || ', ' || b.bill_date || ')', '; ' ORDER BY b.created_at) AS bills
  FROM ap_bills b JOIN tenants t ON t.id = b.tenant_id
 WHERE b.status <> 'CANCELLED' AND b.deleted_at IS NULL
 GROUP BY t.name, b.tenant_id, b.supplier_name, lower(replace(b.supplier_name, ' ', '')), lower(replace(b.bill_number, ' ', '')) HAVING count(*) > 1;

-- 2. Bills, credit notes and monthly bills whose supplier link is a customer record. Nothing is changed or guessed; the names are side by side to compare.
SELECT t.name AS company, x.kind, x.number, x.supplier_name AS name_on_it, c.name AS linked_customer, c.is_supplier AS marked_as_supplier, c.tenant_id <> x.tenant_id AS customer_of_another_company
  FROM (SELECT tenant_id, 'bill' AS kind, bill_number AS number, supplier_name, supplier_id FROM ap_bills WHERE supplier_id IS NOT NULL
        UNION ALL SELECT tenant_id, 'credit note', credit_note_number, supplier_name, supplier_id FROM ap_credit_notes WHERE supplier_id IS NOT NULL
        UNION ALL SELECT tenant_id, 'monthly bill', description, supplier_name, supplier_id FROM ap_recurring_bill_templates WHERE supplier_id IS NOT NULL) x
  JOIN tenants t ON t.id = x.tenant_id LEFT JOIN customers c ON c.id = x.supplier_id
 ORDER BY 1, 2, 3;

-- 3. Cancelled bills whose approval still counts in the ledger. The app lists them for each company, with the correction, on the Bills page.
SELECT t.name AS company, b.supplier_name, b.bill_number, b.total_amount, b.vat_amount, e.entry_number AS journal, e.entry_date
  FROM ap_bills b JOIN acc_journal_entries e ON e.id = b.journal_entry_id AND e.tenant_id = b.tenant_id JOIN tenants t ON t.id = b.tenant_id
 WHERE b.status = 'CANCELLED' AND e.status = 'POSTED' AND e.deleted_at IS NULL ORDER BY 1, 7;

-- 4. Approved Supply Chain invoices without a bill. The hand-off failed for these if they were approved before this change, or the approval itself was refused.
SELECT t.name AS company, i.invoice_number, i.supplier_invoice_ref, s.name AS supplier, i.total_amount, i.status, i.approved_at
  FROM sc_supplier_invoices i JOIN tenants t ON t.id = i.tenant_id LEFT JOIN sc_suppliers s ON s.id = i.supplier_id
 WHERE i.ap_bill_id IS NULL AND i.status = 'APPROVED' ORDER BY 1, 7;

-- 5. Unpaid bills that are only in cancelled batches. They could not be batched again; now they can.
SELECT t.name AS company, b.supplier_name, b.bill_number, b.status, b.total_amount - b.paid_amount - b.credited_amount AS owed
  FROM ap_bills b JOIN tenants t ON t.id = b.tenant_id
 WHERE b.status IN ('APPROVED', 'OVERDUE', 'PARTIALLY_PAID') AND EXISTS (SELECT 1 FROM ap_batch_items i WHERE i.bill_id = b.id)
   AND NOT EXISTS (SELECT 1 FROM ap_batch_items i JOIN ap_eft_batches e ON e.id = i.batch_id WHERE i.bill_id = b.id AND e.status <> 'CANCELLED') ORDER BY 1, 2;

-- 6. How many suppliers each place holds, for the choice in docs/ap/SUPPLIER_RECORDS.md.
SELECT 'sc_suppliers' AS place, count(*) AS suppliers, count(DISTINCT tenant_id) AS companies FROM sc_suppliers WHERE deleted_at IS NULL
UNION ALL SELECT 'fuel_suppliers', count(*), count(DISTINCT tenant_id) FROM fuel_suppliers WHERE deleted_at IS NULL
UNION ALL SELECT 'ap_supplier_banking', count(*), count(DISTINCT tenant_id) FROM ap_supplier_banking
UNION ALL SELECT 'customers marked as supplier', count(*), count(DISTINCT tenant_id) FROM customers WHERE is_supplier AND deleted_at IS NULL
UNION ALL SELECT 'fm_vendors', count(*), count(DISTINCT tenant_id) FROM fm_vendors WHERE deleted_at IS NULL
UNION ALL SELECT 'facility_vendors', count(*), count(DISTINCT tenant_id) FROM facility_vendors WHERE deleted_at IS NULL
UNION ALL SELECT 'event_vendors', count(*), count(DISTINCT tenant_id) FROM event_vendors
UNION ALL SELECT 'names on bills', count(DISTINCT (tenant_id, lower(replace(supplier_name, ' ', '')))), count(DISTINCT tenant_id) FROM ap_bills WHERE deleted_at IS NULL;
