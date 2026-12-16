# POS Phase 2 — Retail operations: design and slicing

Status: design only (patch 0684). Nothing here is built yet. Every slice is off by default or read-only, and none touches the ledger.

## What Phase 2 covers (from the roadmap)

Shift and cash management, returns and exchanges, a reconciliation view, sales by till and cashier, and a margin report.

## Rules that hold for every slice

- Behaviour-preserving: a business that changes no setting sees no change.
- POS records and reports; it does not post new ledger entries in Phase 2. Anything that needs a ledger posting waits for OD-05 (ledger posting model, including per-tender clearing accounts).
- No prices, limits or tiers are set by me (OD-07).
- Signed-off or closed records are not edited in place; corrections are new rows.

## Slices, in the order I propose to build them

| Slice | What | Needs a decision? | Server change | Default |
|---|---|---|---|---|
| 2A | **Sales by till and cashier**: read-only report for a date range. Net of refunds and voids. | No | New read-only route, one query, no migration | On for POS_READ holders (it only reads) |
| 2B (server 0689, screen 0690) | **Cash movements** inside a session: drops to the safe and paid-outs, each with a reason and the person who did it. Shown in the Z-report and in expected cash. Recorded in POS only; no journal. | Partly OD-05 for any later posting; recording alone needs none | New table `pos_cash_movements`, insert-only | Off (`pos_settings.cash_movements`) |
| 2C | **Blind count and variance approval**: the cashier counts without seeing expected cash; a manager approves a variance above a per-business threshold. | Threshold is the owner's number (OD-07); I will not set one | Columns on the session, one route | Off |
| 2D (server 0693, screen 0694, without approvals) | **Returns and exchanges** with a disposition (back to stock, damaged, supplier return). Today a refund always puts stock back. | OD-09 (who may approve) for approvals; disposition itself needs none | Extend refund request; stock rule per disposition | Off; refund behaves as today |
| 2E (server 0691, screen 0692) | **Margin report**: needs the unit cost at the time of sale, which is not stored on sale lines today. Add a cost snapshot column to new lines only; old lines have no cost and are shown as "unknown", never guessed. | OD-05 only if cost of sales is ever posted; reporting needs none | One nullable column, filled at sale | Report appears only once lines have cost |
| 2F (built in 0687) | **Reconciliation view**: per session, expected vs counted by tender, movements, refunds, and the ledger status from 0681. | No | Read-only | On |

## 2A in detail (first to build)

- Route: `GET /api/v1/pos/reports/sales-by` with `from`, `to` (dates), `groupBy` = `TILL` or `CASHIER`. Permission POS_READ, same as the existing Z-report and summary. I propose POS_READ because it exposes no more than the transaction list a POS_READ user can already open; say if you want it manager-only.
- Counts: completed sales add, refunds subtract, voided sales are excluded. Figures are VAT-inclusive totals, with VAT shown separately as the sale rows already hold it.
- Till comes from the sale's cash session (`pos_cash_sessions.till_id`). Sales made before tills existed, or with tills off, appear under "No till".
- Date range is capped (366 days) and results are capped (500 groups) so one request cannot scan everything.
- Time zone: POS settings hold no time zone, so days run in South African time (the zone POS already uses for its Z-report) and the response says so. **Grouping by hour is not built:** it needs the stored time zone of `created_at` confirmed against a real database first, and a wrong guess would put sales in the wrong hour. It stays on the list until you can run one check (see changelog 0685).
- Status: built in 0685 (TILL and CASHIER).

Linked exchanges are designed in `POS_EXCHANGES_DESIGN.md` (0695); the server is built in 0696 (screen X3 not yet).

## Open points for you (defaults apply if you say nothing)

- **P2-1:** 2A is readable by anyone with POS_READ (default), or manager-only.
- **P2-2:** build order 2A, 2F, 2B, 2E, 2D, 2C (default). 2C and 2D wait longest on your decisions.
- **P2-3:** margin uses cost at time of sale for new sales only; old sales show "unknown" (default).
- **P2-4:** cash movements are recorded in POS only, with no ledger posting, until OD-05 is decided (default).

## Tests planned

Pure grouping and rounding rules in a package-private class with javac-checked tests; Mockito service tests; the permission table row; a scratch-Postgres check of any migration run twice.
