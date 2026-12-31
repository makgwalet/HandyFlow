# Where suppliers are kept, and which record to keep

31 December 2026, read from the code and the database structure. **A decision is needed (section 3). Nothing has been merged or linked.**

## 1. The places

| Place | Used by | Holds | Points at it |
|---|---|---|---|
| `sc_suppliers` | Supply Chain; Agriculture asks it for its suppliers | Name, registration and VAT number, B-BBEE, contact, address, bank details, terms, status with history, documents, checked bank changes, portal access | 9 foreign keys: orders, receipts, invoices, items, documents, bank changes, events, portal access, old requisition lines |
| `fuel_suppliers` | Fuel | Name, contact, account number, approval status; bank accounts in `fuel_supplier_bank_accounts` with a second check | Fuel orders, receipts, invoices, rules |
| `ap_supplier_banking` | Accounts Payable | Bank details with a second check, VAT number, email. **Found by name**, not by an ID | Nothing |
| `customers` with `is_supplier` | CRM, and the old idea behind AP | Name, tax number, bank details | `ap_bills.supplier_id`, `pos_purchase_orders.supplier_id` |
| `fm_vendors`, `facility_vendors`, `event_vendors` | Facilities Management, Facilities, Events | Name, service, contact, onboarding status | Their own orders and invoices |
| A name only | Bills, credit notes, monthly bills, subcontract orders, fleet, earthmoving, property, tenders | The text that somebody typed | Nothing |

`ap_credit_notes.supplier_id` and `ap_recurring_bill_templates.supplier_id` have no foreign key. No screen fills in a supplier ID on a bill; only a direct call to the API can.

**Bank details are kept in four places.** Before a payment only Supply Chain's are compared with those of AP, by name (`SupplierPaymentHoldPort`).

## 2. What works now, without a decision

- The Supply Chain hand-off leaves `ap_bills.supplier_id` empty. Before, it put a Supply Chain supplier into a column that points at customers; the database refused it, and with it the approval of the invoice.
- Nothing is lost: `sc_supplier_invoices` holds both the supplier and the bill.
- The foreign key to `customers` stays until the choice is made, because existing bills may use it. `AP_CHECKS_BEFORE_V1549.sql`, query 2, lists them next to the customer's name.
- A supplier is still recognised by the name on the bill, ignoring capitals; for bill numbers also ignoring spaces.

## 3. Recommendation: one record, `sc_suppliers`

It is the only one with a status, documents, a history and checked bank changes, and most tables already point at it. `customers` is the wrong place: it mixes who pays you with whom you pay, and a deletion request for a customer would touch creditors.

It must work without the Supply Chain module, so the table moves to a small shared module (`suppliers`), free of charge, that AP, Fuel, Supply Chain, POS and Agriculture may use.

| Step | What |
|---|---|
| 1 | Shared `suppliers` module around the existing table. Nothing is copied |
| 2 | `ap_bills`, `ap_credit_notes`, `ap_recurring_bill_templates`: supplier link to `sc_suppliers`, filled in from Supply Chain invoices, where it is certain |
| 3 | A screen that proposes matches by VAT number and name; a person confirms each. Never automatic |
| 4 | Bank details in one place. `ap_supplier_banking` and Fuel's follow |
| 5 | Bill numbers unique by supplier instead of by name; drop the key to `customers` |

**Other choices:** a new table for everybody (cleanest, but every module has to move), or `ap_supplier_banking` as the record (AP always has it, but it holds almost nothing and has no ID in use).
