# Warehousing: 3PL billing

Billing is the only warehouse code that touches the ledger. It is built so that every storage line can be explained day by day.

## 1. Storage accruals (V601)
- The accrual job writes **one accrual per stocked position per day** (daily 00:15, zone `handyflow.warehousing.billing-zone`). It is safe to run twice, and safe after a missed day because quantity comes from the movement ledger, not today's balance.
- A billed accrual row is immutable. Quarantined and damaged goods accrue too.

## 2. Which days bill (V630)
Standard rule `ALL_DAYS`: arrival day, dispatch day, weekends and public holidays all bill, and a part day bills in full. A contract may replace the rule for one client or for the whole warehouse. South African public holidays are worked out for a year (twelve holidays, Easter-linked ones, Sunday observed on the next non-holiday); holidays the President declares can be added.

## 3. Which rate applies (V603)
For an item on a day, in this order: item tariff, the item's own rate field, client tariff, client's own rate field, warehouse default tariff, warehouse profile rate. Within one scope, the version with the latest effective date that has started wins; on the same date the most recently created wins. Tariffs are **effective-dated versions**: a change starts today or later; a past day is never re-priced (corrections go through invoice credits).

## 4. Tariff approval (V616)
Off by default. When a warehouse administrator switches it on, a tariff or minimum-charge change is only asked for; another holder of `WAREHOUSING_TARIFF_APPROVE` applies it.

## 5. Free days, fixed fees and minimum charge (V617, V603, V632, V636)
Free days reduce the chargeable quantity of per-unit storage; a fixed pallet or bin fee accrues per occupied position; a minimum charge applies on the basis chosen in settings (a default basis was set in V636).

## 6. Handling
A basic handling fee is computed from shipments and orders touched since the last invoice's period end. The code comments flag this as an approximation (header update time, not a billable-events ledger). Per-activity rate cards are being built in parts (0950 onward): the price list, the per-client switch (off for every client) and manual charges exist, from 0951 the nightly job writes charges for switched-on clients, and from 0952 an invoice for a switched-on client takes its handling fee from those charges instead of this approximation (every other client keeps the approximation). The web screens for it are not built yet.

## 7. The client invoice
1. **Prepare:** `generateInvoice` for a client and period end. Invoice number per client, starting `WHI-` (`WhseNumberGenerator`). Status **DRAFT**; nothing posts to the ledger; the accrual days it covers are reserved.
2. **Approve:** a second person with `WAREHOUSING_BILLING_APPROVE` (the preparer cannot; a sole approver is allowed and flagged). On approval it becomes **SENT** and posts: debit `1100` receivable, credit `4000` revenue, credit `2100` VAT output.
3. **Reject:** `REJECTED`, with a reason of at least 5 characters; the accrual days it reserved are released.
4. **Pay:** `SENT → PARTIAL → PAID`.
VAT is left at zero in this module: the class comment says the treatment is an open question; the operator's tax adviser decides.

## 8. Fallback and limits
The older snapshot method (quantity on hand at invoice time, prorated by days in period over 30) remains only as the fallback for a period with no accruals.

## 9. Package billing check
`WhseTierBillingCheck` compares a tenant's warehouse tier with what the platform bills. The platform still bills one flat catalogue price per module; no tier price bills yet.

## 10. Client view
In the portal a client sees only issued invoices. The plan's "why is this amount on my invoice" drill-down is not built.
