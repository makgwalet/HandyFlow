# POS — API contract

## 1. Existing endpoints (generated from `PosController`, 2026-12-15)

Base `/api/v1`. Authority is the `@PreAuthorize` text. Response wrapper: `ApiResponse<T>`.

| Method | Path | Authority | Handler |
|---|---|---|---|
| GET | `/pos/summary` | POS_READ | getSummary |
| GET | `/pos/cash-sessions/current` | POS_SELL | getCurrentSession |
| GET | `/pos/cash-sessions` | POS_READ | getSessions |
| POST | `/pos/cash-sessions/open` | POS_SELL | openSession |
| POST | `/pos/cash-sessions/{id}/close` | POS_SELL | closeSession |
| GET | `/pos/cash-sessions/{id}/z-report` | POS_READ | getZReport |
| POST | `/pos/sell` | POS_SELL | processSale |
| GET | `/pos/transactions` | POS_READ | getTransactions |
| GET | `/pos/transactions/{id}` | POS_READ | getTransaction |
| GET | `/pos/transactions/{id}/payments` | POS_READ | Payment records of a sale or refund (empty when none were kept) |
| GET | `/pos/transactions/{id}/receipt` | POS_READ | getReceipt |
| POST | `/pos/transactions/{id}/void` | POS_ADMIN or POS_VOID | voidTransaction |
| POST | `/pos/transactions/{id}/refund` | POS_MANAGE | refundTransaction |
| GET | `/pos/barcode/{barcode}` | POS_SELL | lookupBarcode |
| GET | `/pos/stock` | POS_READ | getStockItems |
| GET | `/pos/stock/low` | POS_READ | getLowStock |
| POST | `/pos/stock` | POS_MANAGE | createStockItem |
| PUT | `/pos/stock/{id}` | POS_MANAGE | updateStockItem |
| GET | `/pos/stock/{id}/movements` | POS_READ | getMovements (returns `StockMovementResponse`, same fields in both modes; `id` is the Supply Chain stock record once switched) |
| GET | `/pos/adjustments` | POS_READ | getAdjustments |
| POST | `/pos/adjustments` | POS_MANAGE | createAdjustment |
| POST | `/pos/adjustments/{id}/apply` | POS_MANAGE | applyAdjustment |
| GET | `/pos/purchase-orders` | POS_READ | getPurchaseOrders |
| POST | `/pos/purchase-orders` | POS_MANAGE | createPurchaseOrder |
| POST | `/pos/purchase-orders/{id}/receive` | POS_MANAGE | receiveStock |
| GET | `/pos/settings` | POS_READ | getSettings |
| PUT | `/pos/settings` | POS_MANAGE | updateSettings |

### Behaviour notes (see audit for evidence)

- `POST /pos/sell` takes price and discounts from the body (F-01) and returns 201 with no replay protection (F-02).
- `GET /pos/cash-sessions/current` returns the tenant's one open session, not the caller's.
- `POST /pos/transactions/{id}/refund` needs `POS_MANAGE`, not `POS_REFUND`.
- No endpoint writes an audit record.
- Lists use Spring `Pageable`; stock list is requested with `size=200` by the screen.

## 2. Compatibility rule for changes

Existing clients (the current screen) must keep working. New behaviour is **additive**: new optional fields, new headers, new endpoints. A change that refuses what used to be accepted (for example a price outside policy) is switched on per tenant by a setting that defaults to the old behaviour for existing tenants and to the safe behaviour for new ones, then flipped after the screen is updated.

## 3. Proposed changes, phase 1A (hardening, no new screens)

| Change | Contract |
|---|---|
| Price from server | `SaleLineItem.unitPrice` becomes optional; when absent or equal to catalogue price, the catalogue price is used. A different price needs `POS_SALE_PRICE_OVERRIDE` (or `POS_MANAGE` until the permission exists) and is recorded with `price_source = OVERRIDE` and the user |
| Discount limits | `discountPct` above the tenant limit needs approval permission; response 403 `DISCOUNT_APPROVAL_REQUIRED` with the limit |
| Idempotency | `Idempotency-Key` header or body `clientKey` accepted on `/sell` and `/refund`; same key returns the original result (200 with `replayed: true`) |
| Session on every sale | Every sale made while a session is open is attached to it, cash or not (fix F-05) |
| Refund | Checks `POS_REFUND`; reason code enum plus text; refund amount ≤ amount paid minus earlier refunds; cash refunds reduce expected cash |
| Void | Refused on a sale with refunds, or restores only the unrefunded quantity; reason code; refused after the session closed unless a reversal journal is created |
| Errors | One shape: `{code, message, field?}`; codes listed in §5 |

## 4. Proposed endpoints, later phases

| Area | Endpoints (sketch) |
|---|---|
| Cart | `POST /pos/carts`, `PUT /pos/carts/{id}/lines`, `POST /pos/carts/{id}/hold`, `POST /pos/carts/{id}/checkout` |
| Payments | `POST /pos/sales/{id}/payments`, `POST /pos/payments/{id}/confirm`, `POST /pos/provider/callback/{provider}` (signature verified) |
| Locations and tills | `GET/POST /pos/locations`, `/pos/tills`, `/pos/devices` |
| Shifts | `POST /pos/shifts/open`, `/shifts/{id}/cash-movements`, `/shifts/{id}/count`, `/shifts/{id}/close`, `/shifts/{id}/approve-variance` |
| Returns | `POST /pos/returns`, `/returns/{id}/approve` |
| Pricing | `/pos/price-lists`, `/pos/promotions` |
| Sync | `POST /pos/sync/batches` (idempotent per device batch id) |
| Reconciliation | `GET /pos/reconciliation`, `POST /pos/reconciliation/{id}/resolve` |
| Health | `GET /pos/health` (failed events, pending payments, open shifts) |

## 5. Error codes (proposed)

`VALIDATION`, `NO_OPEN_SESSION`, `INSUFFICIENT_STOCK`, `PRICE_NOT_PERMITTED`, `DISCOUNT_APPROVAL_REQUIRED`, `REFUND_EXCEEDS_PAID`, `ALREADY_REFUNDED`, `SESSION_CLOSED`, `DUPLICATE_REQUEST`, `PAYMENT_NOT_CONFIRMED`, `APPROVAL_REQUIRED`, `FORBIDDEN_SCOPE`.

## 6. Pagination and performance targets (to validate, not measured)

Product search p95 under 300 ms on an indexed catalogue; checkout API p95 under 1 s excluding provider time. No endpoint returns an unbounded list.

## Changes in 0656

- `POST /pos/sell` now answers 422 for an unknown payment method, a quantity of zero or less, a negative price, or a discount outside 0 to 100. With tenant price control on and a seller without `POS_MANAGE`/`POS_ADMIN`, it also answers 422 for a changed price, a custom item or a discount above the limit.
- `GET`/`PUT /pos/settings` gain `enforcePriceControl` (boolean) and `maxDiscountPctWithoutOverride` (0 to 100). Both optional on `PUT`.

## Changes in 0658

- `GET`/`PUT /pos/settings` gain `accurateCashUp` (boolean, optional on `PUT`, default off).

## Changes in 0660 and 0661

- `POST /pos/transactions/{id}/refund`: authority is `POS_MANAGE` or `POS_REFUND`; request gains optional `reasonCode`.
- `GET`/`PUT /pos/settings` gain `enforceRefundLimit`, `maxRefundWithoutManager`, `glCashAccountCode`, `glRevenueAccountCode`, `glVatAccountCode`, `netRefundsInLedger` (all optional on `PUT`).
- New: `POST /pos/cash-sessions/{id}/repost-journal` (`POS_MANAGE`), 27 routes in total.

## Stock cut-over routes (0669)

All four need `POS_ADMIN`. They live in `PosStockCutoverController`, outside the 27-route `PosController` table.

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/pos/stock-cutover/report` | POS_ADMIN | Read only: blocking findings, and POS vs Supply Chain quantity per item |
| POST | `/pos/stock-cutover/copy-balances` | POS_ADMIN | Writes each POS balance into Supply Chain as one opening balance; repeatable; never adds to existing stock |
| POST | `/pos/stock-cutover/switch` | POS_ADMIN | Moves the tenant to Supply Chain stock; refused while any blocking finding remains |
| POST | `/pos/stock-cutover/revert` | POS_ADMIN | Back to POS stock; refused once any sale, refund or void has moved Supply Chain stock |


### Behaviour once a tenant is on Supply Chain stock (0670)

- `GET /pos/stock`, `/pos/stock/low`, `/pos/stock/barcode/{code}`, `/pos/stock/{id}/movements` and the dashboard stock counts read Supply Chain. Item ids are Supply Chain stock record ids. `qtyReserved` is 0, `availableQty` equals on hand, and the selling price comes from the catalogue.
- `POST/PUT /pos/stock`, stock adjustments (create and apply), purchase orders (create and receive) are refused with a 422 pointing to Supply Chain. Reading the old POS adjustments and purchase orders still works.
- `GET /pos/settings` has a read-only `stockSource` (`POS` or `SUPPLYCHAIN`); it can be changed only through `/pos/stock-cutover/*`.


### Tills (0672)

| Method | Path | Authority | Notes |
|---|---|---|---|
| GET | `/pos/tills` | POS_READ | List tills |
| POST | `/pos/tills` | POS_ADMIN | `{code, name}`; code is 1 to 20 letters, digits or dashes, upper-cased, unique per tenant |
| PUT | `/pos/tills/{id}` | POS_ADMIN | `{name?, active?}`; a till with an open session cannot be retired |
| POST | `/pos/tills/multi-till` | POS_ADMIN | `{enabled}`; on needs no open session and one active till; off needs no open till session. No effect on sales until 1B-2b |

`GET /pos/settings` now also returns a read-only `multiTill`.

### Till header (0673)

With several tills on, `GET /pos/cash-sessions/current`, `POST /pos/cash-sessions/open`, `POST /pos/sell` and `POST /pos/transactions/{id}/refund` read the till from the optional header `X-Pos-Till` (a till id). Without the header, or with a till that has no open session, a cash sale answers "Choose which till you are working at." or "No open cash session…". Card and EFT sales and refunds never block for want of a session, as before. `CashSessionResponse` gains `tillId` and `tillName` (null when tills are off). With several tills off the header is ignored.

`CashSessionResponse` also carries `journalStatus` (NOT_DUE, POSTED, SKIPPED, FAILED, or null for sessions closed before 0681) and `journalError` (0681).

`GET /pos/attention` (POS_MANAGE, 0682, widened in 0708): list of `CashSessionResponse` for closed sessions whose journal failed, and closed sessions with no posting record (`journalStatus` null) closed since the business's first recorded attempt and more than 10 minutes ago; newest 50.

`GET /pos/reports/sales-by?from=YYYY-MM-DD&to=YYYY-MM-DD&groupBy=TILL|CASHIER` (POS_READ, 0685): `{groupBy, from, to, timeZone, groups[], totals}`; each line has `key, label, salesCount, salesTotal, refundCount, refundTotal, netTotal, netVat`. At most 366 days and 500 groups.

`GET /pos/cash-sessions/{id}/reconciliation` (POS_READ, 0687): cash (opening, expected, counted, variance, expected now, changedSinceClose), sales, refunds and net, tenders from payment records with counts of sales that have no record or whose records do not add up, ledger status, and `findings` (plain sentences). Read-only.

Cash movements (0689; off unless `cashMovements` is on in POS settings, otherwise POST is refused):
- `POST /pos/cash-sessions/{id}/movements` (POS_SELL) body `{type: DROP|PAID_OUT|PAID_IN, amount, reason?, clientKey?}` returns 201 with the entry. PAID_OUT needs a reason. Open sessions only. A drop or paid-out is refused if the drawer (opening float + expected cash) would go below zero. The same `clientKey` on a session records once.
- `GET /pos/cash-sessions/{id}/movements` (POS_READ): the session's entries, oldest first.
- `PUT /pos/settings` accepts and `GET /pos/settings` returns `cashMovements`.

`GET /pos/reports/margin?from=YYYY-MM-DD&to=YYYY-MM-DD` (**POS_MANAGE**, 0691): `{from, to, timeZone, items[], totals}`; each line has `key, label, qty, revenue (ex-VAT), unknownCostRevenue, cost, margin, marginPct`. Sales less returns; margin is worked out only on lines whose cost was known at the time of sale; `marginPct` is null when none was. At most 366 days and 500 items. Sale lines now carry `unit_cost` (V1334); it is not in any existing response.

`GET /pos/reports/ledger-reconciliation?from=YYYY-MM-DD&to=YYYY-MM-DD` (**POS_MANAGE**, 0706, read-only): `{from, to, timeZone, buckets[], tenders[], shifts[], shiftsCapped, notInLedgerNet, shiftsDiffering, driftChecked, notes[]}`. A bucket is `POSTED`, `NOTHING_TO_POST`, `SKIPPED`, `NOT_YET_DUE`, `FAILED`, `NEVER_ATTEMPTED` or `NO_SHIFT`, with `salesCount/salesTotal/refundsCount/refundsTotal/net`, `shifts` and `notInLedger`. Each shift line has `number, bucket, postingKey, journalError, confirmedEntry, postedTotal, currentTotal, differs` (0717: `confirmedEntry` is the journal number Accounting reports when POS's own record is behind; `differs` is null when no amount was kept). Each shift line also has `tenders[]` (0720): `{tender, salesCount, salesTotal, refundsCount, refundsTotal, net}` by payment method, POS's side only. The response also carries `shiftsDiffering` and `driftChecked` (at most 200 shifts compared). It asks Accounting read-only and posts nothing. At most 366 days and 500 shifts. It reads POS's own records and posts nothing.

`GET /pos/reports/untyped-items?from=YYYY-MM-DD&to=YYYY-MM-DD` (**POS_MANAGE**, 0709, read-only): `{from, to, timeZone, itemsChecked, itemsCapped, items[], notes[]}`; each line has `itemId, name, sku, kind (NO_TYPE | NOT_FOUND), qtySold, lastSold`. Only items POS sold in the period are checked (at most 500, most sold first); at most 366 days.

`POST /pos/transactions/{id}/refund` (0693): each line in `items` may carry `disposition`, `RESELLABLE` (default, the old behaviour) or `DAMAGED`. A damaged item is refunded as usual but never goes back on the shelf. One item cannot be both in the same refund. The refund line keeps the choice.

## POST /api/v1/pos/transactions/{id}/exchange (0696)

Needs POS_SELL and (POS_MANAGE or POS_REFUND), and the **Exchanges** setting (default off). Optional `X-Pos-Till` header.
Body: `returnItems[]` (same lines as a refund, optional `disposition`), `reason`, `reasonCode`, `newItems[]` (same lines as a sale), `differenceMethod` (CASH, CARD or EFT, only when the new items cost more), `amountTendered` (CASH), `paymentRef`, `notes`.
Returns 201 with `exchangeId`, `returnedTotal`, `newTotal`, `customerPays`, and the `refund` and `sale` transactions. Refused when: the setting is off, the sale is on account or is itself a refund, the new items cost less, the method is missing or wrong, or cash does not cover the difference. Settings PUT accepts `exchanges`.

## GET /api/v1/pos/customers/search?q= (0701)

POS_SELL. Active CRM customers whose name, email or phone starts with `q` (at most 10, by name; nothing under two characters; `%`, `_` and `\` are ignored). Returns `id`, `name`, `email`, `phone`, `blocked`. `POST /pos/sell` now checks a `customerId` against the tenant's CRM and refuses an unknown one ("That customer was not found..."); a typed `customerName` with no id is untouched, and a blank name takes the CRM name.

## GET /api/v1/pos/customers/{customerId}/purchases?page=&size= (0702)

POS_READ. A linked customer's POS sales and refunds, newest first (voided sales left out), page size 1 to 50 (default 20). Returns `salesCount`, `salesTotal`, `refundsCount`, `refundsTotal`, `netTotal`, `lastPurchaseAt` (all over every row, not just the page) and `rows[]` with `kind` (SALE or REFUND), number, date, total, payment method and a short `items` summary. POS's own records only; a customer with none gets zeros.

`POST /pos/price-cart` (**POS_SELL**, 0723, read-only): body `{items:[{catalogueItemId?, itemName?, qty, unitPrice, discountPct?}], transactionDiscountPct?}` (1 to 200 lines). Returns `{lines:[{catalogueItemId, itemName, qty, unitPrice, discountPct, discountAmount, vatRate, vatAmount, lineTotal}], subtotal, discount, vat, total, vatLabel}`. It prices the cart with the same rule as `POST /pos/sell` and saves nothing, checks no stock and moves none. `vatLabel` is `VAT (15%)` only when every line has the same rate, otherwise `VAT`. A line with a quantity of zero or less, a negative price or a discount outside 0 to 100 is refused with a plain message.

`GET /pos/reports/tax-classes?from=YYYY-MM-DD&to=YYYY-MM-DD` (**POS_MANAGE**, 0730, read-only): `{from, to, timeZone, lines:[{taxClass, label, net, vat, gross}], total, transactionVat, transactionTotal, vatDifference, totalDifference, notes[]}`. `taxClass` is `STANDARD`, `ZERO_RATED`, `EXEMPT` or `NOT_RECORDED` (lines sold before 0730). Sales less refunds, days in South African time, at most 366 days. `vatDifference` and `totalDifference` are the sales themselves less the lines (a sale-level discount is not on the lines). Not a VAT return.

`GET /pos/account-invoices` (**POS_MANAGE**, 0733, read-only): the last 200 completed sales paid wholly on account with no finished invoice, newest first: `[{saleId, transactionNumber, soldAt, customerId, customerName, total, state, invoiceNumber, note}]`. `state` is null (no attempt), `NONE`, `CLAIMED`, `FAILED` or `NOT_LINKED`.

`POST /pos/transactions/{id}/invoice` (**POS_MANAGE**, 0733): makes or retries the **draft** invoice for one sale on account; returns the same row. Never issues the invoice and never changes the sale. Refused (message in the body) when the sale is not a completed whole ACCOUNT sale, has no customer, is already invoiced or being invoiced, or its lines do not add up to the total charged. An invoice that was made but not linked is never made again.

`/pos/offline/*` (0773, O2; no sale uses these yet):
- `GET /pos/offline/settings` (**POS_READ**): `{enabled, ready, maxSaleValue, maxTotalValue, maxSales, maxSnapshotAgeHours, priceTolerancePct, maxClockSkewMinutes}`. No row means off. `ready` is true only when on and all four limits are set.
- `PUT /pos/offline/settings` (**POS_ADMIN**): same fields without `ready`. Switching on needs the first four limits; one sale may not be allowed to exceed the whole amount a till may hold. `priceTolerancePct` and `maxClockSkewMinutes` are optional and, when unset, the sync checks that use them are skipped. Audited.
- `GET /pos/offline/devices` (**POS_MANAGE**): `[{id, clientDeviceId, code, name, tillId, registeredAt, lastSyncAt, revoked, revokedAt, revokedReason}]`.
- `POST /pos/offline/devices` (**POS_ADMIN**): `{clientDeviceId, code, name, tillId?}`. `clientDeviceId` is the till id shown in the till app's Settings; `code` is 2 to 8 letters or digits, upper-cased, unique per business (it prefixes the till's offline slip numbers). Audited.
- `POST /pos/offline/devices/{id}/revoke` (**POS_ADMIN**): `{reason}` (1 to 200 characters, required). The till and the reason stay on the register. Audited.

`GET /pos/offline/snapshot?since=<version>` (**POS_SELL**, 0774, O3, read-only): the offline price list. Refused ("not switched on") unless offline selling is on and every limit is set. Returns `{version, generatedAt, pricesIncludeVat, maxSnapshotAgeHours, itemCount, skipped, unchanged, items:[{catalogueItemId, itemName, sku, barcode, sellingPrice, vatRate, taxClass, qtyOnHand}]}`. Only catalogue items with a price above zero are sent; the rest are counted in `skipped`. VAT rate and class are found the way the till's own pricing finds them (including the company VAT setting). `version` is a 16-character stamp of names, codes, prices, rates, classes and the VAT-inclusive setting; stock quantities are not in it, so a sale does not change it. With `since` equal to the current version, `unchanged` is true and `items` is empty. More than 5000 items is refused with a message rather than cut short.

`POST /pos/offline/sync` (**POS_SELL**, 0775, O4): body `{clientDeviceId, sales:[{clientTransactionId, localNumber, soldAt, cashSessionId?, paymentMethod, amountTendered, transactionDiscountPct?, customerId?, hasSplit, items:[{catalogueItemId, itemName, qty, unitPrice, discountPct}]}]}`, at most 200 sales. Answers `{results:[{clientTransactionId, result, reason, saleId, transactionNumber}]}`, one per sale, in order; one bad sale never loses the others.
- `ACCEPTED`: saved by the ordinary sale route as a cash sale under the sale's own id, in the till's open shift (`PosService.processOfflineSale`, price control not overridden). **If stock was short (0776, O7)** the sale is still saved, stock goes below zero, `reason` says so, and a stock note is left in the log for whoever controls stock.
- `DUPLICATE`: the id was already received; the original sale (or waiting exception) is returned and nothing is saved.
- `EXCEPTION`: **not saved as a sale.** Kept in the offline log with its items, prices and cash for a manager. Causes: the shift it names is closed or not the open one; a discount; an item no longer for sale; a price beyond the owner's tolerance (only if set); worth more than the one-sale limit; the till's clock ahead of the server's by more than the owner's limit (only if set); or the ordinary sale route refused it (for example short cash or price control). **Short stock no longer holds a sale (0776, O7):** see below. Every cause that applies is listed.
- `REJECTED`: offline off, unknown or revoked till, a missing or badly formed sale id, no items or a bad quantity or price, anything but plain cash, a split, or a customer. Kept in the log too.
- A sale id is accepted at most once and has at most one open exception (database indexes). Retrying a refused sale after it is fixed is allowed.
- The saved sale carries the time it arrived; the till's own sale time is kept in the log (`soldAt`).

`GET /pos/offline/exceptions` (**POS_MANAGE**): open exceptions and refusals, newest first, at most 200: `[{id, clientTransactionId, result, reason, localNumber, soldAt, receivedAt, deviceId, payload}]`. `payload` holds items, prices and cash only; never a payment reference, a card, a customer or a split.

`POST /pos/offline/exceptions/{id}/dismiss` (**POS_MANAGE**): `{note}` (1 to 300 characters). Records that a manager dealt with it (for example keyed it in by hand). **Makes no sale and moves no stock or cash.** Once only. Audited.

Stock notes (0776, O7): `GET /pos/offline/exceptions` also returns `ACCEPTED` rows that carry a `stockNote` and no decision, and each row now has `stockNote` and `saleId`. `POST .../dismiss` works on them too (it records that stock was dealt with; it does not change stock).

`POST /pos/offline/exceptions/{id}/post` (POS_MANAGE; 0779, O9): body `{ note }` (1 to 300 characters). Posts a **held** (`EXCEPTION`, undecided) sale as the till made it: cash only, the till's own quantities and prices, under the sale's own id, through the ordinary sale route in the till's open shift. Answer: `{ saleId, transactionNumber, stockNote }`. Refused in words when: not a held sale; already decided; the till is unknown or stopped; a sale with that id already exists; nothing readable was kept; the ordinary route refuses (for example no open shift, or price control). Controls are not widened: price control is not overridden. If stock is short the sale is still saved and `stockNote` says what was short. The log row records the decision (ACCEPTED), the sale, the note and who did it; the audit trail records `POS_OFFLINE_EXCEPTION_POSTED`.
