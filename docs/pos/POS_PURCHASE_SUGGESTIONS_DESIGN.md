# POS purchase suggestions from Supply Chain — design

Status: design in 0698; the card is built in 0699 on the defaults PS-1 to PS-3.

## The finding that shapes this

Supply Chain already has the engine. `GET /api/v1/supply-chain/replenishment` returns, per item, what is available, what is on order or requested, daily demand over the last 90 days (sales movements), days of cover, the supplier's actual lead time, a suggested quantity, an urgency and a reason, and a supplier and price from an active contract when one exists. `POST .../replenishment/requisition` raises a **draft** requisition that still has to be submitted and approved. There is a Replenishment tab in Supply Chain.

POS must not own stock, procurement or suppliers, so POS builds **no second suggestion engine**. The Phase 3 item becomes: show Supply Chain's recommendations where the shop manager already works, and send them to Supply Chain to act.

## What I propose

A small read-only card at the top of POS's Stock screen: **"Running low (from Supply Chain)"**.

- Shows the most urgent recommendations (item, available, days of cover, suggested quantity, urgency, reason), at most 10, most urgent first, with a link "Open in Supply Chain" to the Replenishment tab where the person can raise a draft requisition.
- Reads the existing endpoint through the existing API client. **No POS server change, no migration, no new permission, no setting.**
- Appears only when all of these hold; otherwise it is simply not there (never an error banner):
  - the tenant's stock source is Supply Chain (before the switch there is no Supply Chain stock to read; POS's own low-stock list stays as it is);
  - the person holds a Supply Chain read permission (the endpoint answers 403 otherwise);
  - the company's plan includes Supply Chain (the endpoint refuses otherwise).
- Never writes. It does not raise requisitions from POS in this slice (see PS-2).

## Why front end only

Supply Chain's API already carries the entitlement and permission checks. A POS server route that called it would only copy those rules and add a second place to keep right. If you later want a POS-side summary for mobile or reports, a facade method in Supply Chain is the clean way, and I would add it then.

## Out of scope

- Any ordering, supplier choice or approval inside POS.
- Suggestions before the stock switch (no Supply Chain data).
- Forecasting beyond what Supply Chain already does. No seasonality or promotion effects.
- Prices: none are set or shown by POS; the card shows quantities only (supplier price stays in Supply Chain).

## Points for you (defaults apply if you say nothing)

- **PS-1:** front-end card only, reading Supply Chain's existing endpoint (default), or add a Supply Chain facade method first.
- **PS-2:** link to Supply Chain to raise the requisition (default), or a "Raise draft requisition" button on the card for ticked lines using the existing endpoint. The second needs SCM_REQUISITION_CREATE and makes POS write into procurement, which I would avoid.
- **PS-3:** how many items to show (default 10).

## Tests planned

A small pure helper (sort by urgency, cap, shape) with tests; component tests for hidden-on-403, hidden-when-not-Supply-Chain, rows and the link. No Java.
