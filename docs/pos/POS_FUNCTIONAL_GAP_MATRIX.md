# POS — functional gap matrix

Classification (from the brief): Complete and tested · Implemented but incomplete · Backend only · Frontend only · Mocked · Duplicated · Missing · Unsafe · Not integrated · Requires redesign. Priority P0 (needed before POS is a production transaction platform) to P3. Complexity S, M, L, XL (relative effort, not a time estimate).

The evidence for each row is in `POS_EXISTING_STATE_AUDIT.md` (finding ids F-xx).

| # | Domain | Exists today | Classification | Exact gaps | Priority | Cx |
|---|---|---|---|---|---|---|
| 1 | Configuration and profiles | `pos_settings` holds only cash-variance tolerances | Missing | No profiles, versioned configuration, location inheritance, setup wizard | P1 | L |
| 2 | Checkout and cart | One-shot `POST /sell`; client builds cart; hold/resume absent | Implemented but incomplete, **Unsafe** (F-01, F-02) | Server cart, hold/suspend, price from server, idempotency, bundles, weighed items, open-price permission | P0 | L |
| 3 | Product search and barcode | `GET /barcode/{code}`; catalogue list fetched whole | Implemented but incomplete | Server-side search by name/SKU/PLU, paging, variants | P1 | M |
| 4 | Pricing and promotions | None server-side; price from request | **Unsafe**, Missing engine | Price source, price lists, promotions, margin rules, explain-why | P0 (price source) / P2 (promotions) | L |
| 5 | Tax | `VatRateProvider` rate per item; exempt flag | Implemented but incomplete | Zero-rated vs exempt vs standard, inclusive/exclusive choice, rounding policy, VAT on transaction discount (F-07) | P0 | M |
| 6 | Payment orchestration | Labels only | **Unsafe**, Missing | Payment records with lifecycle, provider reference, pending/failed/confirmed, refunds to method, account sales to Invoicing, voucher | P0 | XL |
| 7 | Receipts and tax invoices | HTML receipt, number `POS-nnnnnn` | Implemented but incomplete | Tax-invoice content check, credit-note numbering, reprint log, email | P1 | M |
| 8 | Returns and refunds | Refund against original, qty-capped | Implemented but incomplete, defects F-07, F-09, F-12 | Reason codes, approval limits, disposition (restock / quarantine / write-off), exchange, no-receipt policy | P0 | L |
| 9 | Till and cash management | Tenant-wide session, float, variance | Implemented but incomplete (F-10) | Tills, per-cashier sessions, cash drops, paid-outs, blind count, handover, reopening | P0 | L |
| 10 | Shifts and cash-up | Open, close, Z-report | Implemented but incomplete (F-05, F-09) | Non-cash totals per session, refunds in expected cash, supervisor review | P0 | M |
| 11 | Multi-branch, multi-till | None | Missing | Location model, scope in every query | P1 | XL |
| 12 | Stock integration | Own stock tables | **Duplicated** (F-04) | Move to Supply Chain inventory as the only balance; availability, reservation, movement per sale | P0 (decision) / P1 (build) | XL |
| 13 | Customer and loyalty | `customerId` link; no loyalty | Not integrated, Missing | CRM lookup, history, points, groups, consent | P2 | L |
| 14 | Gift cards and vouchers | `VOUCHER` label | Missing | Whole engine and liability reporting | P2 | L |
| 15 | Order management | None | Missing | Holds, deposits, click-and-collect, delivery | P2 | XL |
| 16 | Mobile POS | None | Missing | Handheld UI, device registration, same API | P2 | L |
| 17 | Offline and sync | None | Missing | Local queue, idempotent sync, conflict log, per-tender offline policy | P1 | XL |
| 18 | Hospitality extension | None | Missing | Menu, modifiers, tables, kitchen tickets | P2 | XL |
| 19 | Wholesale extension | None | Missing | Customer prices, quotations, account sales | P2 | L |
| 20 | Forecourt shop | Fuel records pump-system sales separately; no POS link | Not integrated | Shop sales through POS with Fuel-owned pump lines referenced, not copied | P2 | M |
| 21 | Reconciliation | Cash variance only | Implemented but incomplete | Payment settlement, sales-to-stock and sales-to-ledger, exception queue | P1 | L |
| 22 | Reporting and analytics | Summary, Z-report, top items, payment mix | Implemented but incomplete | By till, cashier, hour, margin, branch; projections that do not scan all rows | P1 | M |
| 23 | Device and hardware | None | Missing | Registration, revocation, printer and drawer status | P2 | L |
| 24 | Approvals and workflows | Platform approval engine exists, unused by POS | Not integrated | Discount, refund, price, till reopen, write-off approvals with maker-checker | P0 (refund, discount) | M |
| 25 | Enterprise administration | None | Missing | Central policy, SSO/SCIM at platform level, exports, retention | P3 | L |

## Cross-cutting gaps

| Topic | State |
|---|---|
| Audit trail | None (F-13) |
| Accounting | One hard-coded batch at close; non-cash and refunds absent (F-05, F-06) |
| Tests | 7 arithmetic tests only (F-21) |
| Permissions | Four broad ones in use; `POS_REFUND`, `POS_CASHIER` unused |
| Pagination | Lists page; whole-catalogue fetch on screen (F-20) |
| Concurrency | None (F-03, F-10) |
| Idempotency | Platform filter exists, POS does not use it (F-02) |
