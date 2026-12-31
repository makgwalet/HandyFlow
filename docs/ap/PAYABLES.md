# Accounts Payable: cancelling, batches and bill numbers

Who may approve, reject, release and pay, and the stricter payment checks: `PAYMENT_CONTROLS.md`.

## Cancelling a bill (V1548)

| Bill | Who | What happens |
|---|---|---|
| Not approved | AP_MANAGE, with a reason | Cancelled at once. If its approval still waits in the inbox, approving it later posts nothing |
| Approved | One person asks (AP_MANAGE), a second agrees (AP_MANAGE and AP_APPROVE) | The journal is reversed, the project gets its cost back once, the bill is cancelled. All or nothing |

- **While it waits** the bill is not paid and not put in a batch. *Keep the bill* ends the waiting.
- **Alone in the company:** when nobody else holds both rights, the same person may agree. That is written to the audit trail, as elsewhere.
- **The reversal** is posted once for each bill (`ap:bill-cancelled:<bill id>`), linked to the original, and dated today; the day of the bill when that is later. When today is closed it is refused and nothing changes. If the journal was already reversed by hand, no second one is posted.
- **Refused:** paid, part paid or credited; in a payment batch; with a credit note that waits; already cancelled; **or its VAT is in a VAT period that is closed** (`BILL_VAT_DECLARED`). The last is the careful choice until the owner decides.
- **Without Accounting** there is no journal; the rest is the same. Before, the project kept the cost.
- **Supply Chain:** cancel the bill first, then the supplier invoice can be cancelled and the order is a commitment again. Fuel, Insurance and Subcontract keep the link to the cancelled bill and cannot send the same item again yet.

`GET /api/v1/ap/reports/cancelled-with-journal`, also on the Bills page, lists bills that were cancelled before this and still count in the ledger, each with its correction. It posts nothing.

## Batches

A bill is free when no DRAFT or SUBMITTED batch holds it. A company makes one batch at a time, so of two people with the same bill one is told which batch has it.

## Bill numbers (V1549)

Unique for a supplier in a company, ignoring capitals and spaces. A cancelled bill gives its number back. The supplier is the name on the bill: `SUPPLIER_RECORDS.md`.

## Release

1. `AP_CHECKS_BEFORE_V1549.sql`, query 1, must give no rows.
2. Deploy: V1548 and V1549 run before the new code starts. V1549 builds its index without locking the table.
3. Read the list of old cancellations with the accountant.

Going back restores the code. Reversals that were posted stay as journals. The old number key can only come back while no two suppliers share a number.

## Tests

`PayablesIntegrationTest`, `PurchaseToPaymentIntegrationTest` (order to payment, comparing creditors in the ledger with open bills after every step), `ApControllerCancelTest`. Where they were written there was no Maven and no Docker: the first two ran unchanged against PostgreSQL 16, with the real services and small stand-ins for Spring and JPA.
