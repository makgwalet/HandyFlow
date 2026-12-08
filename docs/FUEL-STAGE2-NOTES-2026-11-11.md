# Fuel Stage 2: order-to-cash core

Date: 2026-11-11. Patches 0747 (backend) and 0748 (web), on top of Stage 1 (0745, 0746). Apply with `git am -3`.

## Honest status
- Java was only syntax-parse-checked. **Maven and the backend tests were never run** (Maven Central unreachable). Run `mvn test -Dtest='Fuel*'` first; also run the Spring Modulith structure test, because the fuel module now depends on `invoicing`.
- V651 was applied on scratch Postgres 16 (after V650) with stub referenced tables; constraints exercised. Not run against the real schema.
- Web: 45 vitest tests pass in `src/pages/fuel`; `tsc --noEmit` is clean.

## Finding that changed the plan
The gap analysis said Agriculture creates invoices through Invoicing. It does not: it only reads them. What does exist is `InvoicingFacade.createDraftInvoice`, `findOutstandingInvoices` and `vatTreatment`, so Fuel uses those. **Fuel only ever creates a DRAFT invoice.** Issuing it, ledger posting, VAT return and payment stay in Invoicing, so INV-01 does not block this stage, but invoices issued from Fuel inherit whatever INV-01 leaves open.

## What it adds
**Orders (2A).** Quotation -> Confirmed -> Part delivered -> Delivered, or Cancelled. One product line per order. Quotes can be edited and expire; confirmed terms are fixed. Order numbers SO-YYYY-NNNNN.
- **Credit check on confirm:** exposure = unpaid invoices (minus paid and credited) + delivered-not-invoiced + other open orders' undelivered value + this order. Over the limit is refused unless the user has the new `FUEL_CREDIT_OVERRIDE` permission and gives a reason (stored on the order). A customer on credit hold is always refused. A credit limit of 0 means a cash customer: every order needs an override.
- **Allocation:** confirming reserves the ordered litres from the chosen tank (same fuel type) as an ORDER reservation; if available-to-promise is short, confirm fails with the stock message and nothing changes.
- **Loads:** schedule loads against the order (never more than ordered minus delivered minus scheduled). Completing a load may use the order's own reservation; the order status follows delivered litres and the reservation is resized to what is still owed. Reversing a delivery recomputes the same way (if the stock was meanwhile promised elsewhere, the order is left unreserved and a warning is logged).
- Cancelling is refused while loads are scheduled; it releases the reservation; delivered litres stay delivered.

**Loading (2B).** Record loaded litres and seal numbers on a scheduled/in-transit load. The Orders screen shows loaded vs delivered and flags a difference over 0.5% "needs review". It is never written off automatically.

**Invoicing (2C).** "Delivered, not invoiced" queue grouped by customer. Choose loads for one customer, create a draft invoice (one line per delivery at the delivery price, VAT rate from the tenant's VAT setting, due date from the account's payment terms). Safeguards: atomic claim so a double click cannot invoice twice; a failure is recorded on the deliveries and they stay in the queue with the reason; an invoiced delivery cannot be reversed until its invoice is credited.

## Known limits
- Quotations are not versioned and have no PDF or e-mail yet; one product line per order.
- No backorder or partial-confirm: if the tank cannot cover the order, confirm is refused.
- Overdue invoices are not a separate block; they only count as exposure. Credit hold remains manual.
- If an issued invoice is later cancelled in Invoicing, the deliveries stay marked INVOICED (no re-queue yet).
- Invoice line total (litres x price) can differ by cents from the delivery's rounded total.
- If linking fails after Invoicing created the invoice (very unlikely), the user is told not to re-invoice; the stale claim reappears after 15 minutes, so check Invoicing first.
- Deliveries scheduled on the old Deliveries screen are not tied to an order; walk-in deliveries cannot be invoiced from here.
- No customer portal, planning board, tankers/compartments or mobile POD yet (Stage 3).
- Multi-line orders, price lists and contract pricing are Stage 4.

## Manual checks after applying
1. V651 applies; `FUEL_CREDIT_OVERRIDE` exists and ADMIN has it.
2. Create account (limit R1,000,000), quote 30,000 L DIESEL at R22.50, confirm from a tank with 40,000 L: Stock position shows 30,000 reserved.
3. Confirm a second order that takes exposure over the limit: refused for a normal user; OK for an override user only with a reason.
4. Put the customer on credit hold: confirm, schedule load and dispatch all refused.
5. Schedule a 10,000 L load, record loading 10,000 L, complete with 9,800 L: order becomes Part delivered, reservation now 20,000 L, variance flag shows.
6. Delivered, not invoiced: select the delivery, create draft invoice; open it in Invoicing, check lines, VAT and due date. Try again: nothing left in the queue. Try reversing the delivery: refused.
7. Make Invoicing fail (e.g. remove the customer in a test tenant): delivery stays queued with the reason.
8. Second tenant sees none of the orders, queue or reservations.

## Next: Stage 3 (distribution)
Tankers and compartments, driver allocation from Fleet/HR, planning board, driver mobile capture with offline and duplicate-safe submission, customer portal.
