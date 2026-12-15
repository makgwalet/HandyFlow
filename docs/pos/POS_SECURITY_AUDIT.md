# POS — security audit

Read from code only. Nothing was run against a live system. "Not verified" means exactly that.

## 1. Tenant isolation

| Check | Result | Evidence |
|---|---|---|
| Controller takes tenant from the login | Yes, every method uses `TenantContext.getTenantIdAsObject()` | `PosController.java` |
| Repository lookups by id include tenant | Yes for transactions, sessions, stock, settings (`findByIdAndTenantId`, `findByTenantIdAnd…`) | `PosService.java` |
| Aggregate queries by session id | Take only the session id (`sumCashSalesBySession`). Safe today because callers load the session by id **and tenant** first, but a future caller could pass a foreign id | `PosTransactionRepository.java:77-120` |
| Child tables carry `tenant_id` | Yes (`pos_transaction_items.tenant_id`), but the only filter is `transaction_id` | `findByTransactionId` |
| Endpoint-level cross-tenant test | **None** | only one test class exists |
| Entitlement | `/api/v1/pos/` mapped to module `pos`; enforcement is a platform switch (log-only while off) | `ModuleEntitlementPaths.java:40` |

Verdict: scoping is consistently applied in the code read, but nothing proves it.

## 2. Authorisation

| Finding | Severity | Detail |
|---|---|---|
| Price and discount under cashier control | **High** | F-01. `POS_SELL` alone lets a user set price, line discount and transaction discount |
| Refund authority is `POS_MANAGE` | Medium | Includes stock and purchasing; `POS_REFUND` unused |
| Void is `POS_ADMIN` only | Low | Good restriction; but no reason code, no approval, no session check |
| No separation of duties | Medium | A user can sell, refund and close their own session; no maker-checker |
| No amount limits | Medium | Refund and discount have none |
| Frontend-only gating | Not verified | The screen may hide buttons by permission; the backend checks above are what count |

## 3. Money and data integrity

| Risk | Where | Effect |
|---|---|---|
| Duplicate sale on retry or double click | F-02 | Two sales; or a 500 on the number race |
| Oversell under concurrency | F-03 | Negative or wrong stock |
| Wrong cash-up | F-09, F-10 | False variance; alerts and notifications on honest cashiers |
| Unposted revenue | F-05, F-06 | Ledger understates card/EFT sales and misses refunds |
| Double restock on void | F-08 | Stock overstated; shrinkage hidden |
| Over-refund after transaction discount | F-07 | Cash out exceeds cash in |

## 4. Payments and sensitive data

| Topic | Finding |
|---|---|
| Card data | No card numbers or PIN fields appear in the request records or entities read (`paymentRef` is free text up to 100 characters). A cashier could type anything in it, including a card number; there is no input control |
| Provider integration | None; **no webhook, signature check or terminal pairing exists to review** |
| PCI scope | Not assessed. Do not claim PCI compliance. Scope depends on the provider and device chosen |
| Secrets | None found in the module |

## 5. Logging and audit

No audit-trail facade use; no activity table (F-13). Log lines mention the user id for voids and refunds. Receipts and Z-reports are regenerated on demand, so a reprint is not recorded.

## 6. Input validation

`ProcessSaleRequest` validates `items` not empty only. Not checked in the DTO: positive quantity, non-negative price, discount range 0 to 100, payment method values, maximum line count, string lengths. (The database has a CHECK on payment method.) Whether the service validates quantity or price elsewhere was not seen in `processSale`; a negative quantity would reduce `available` checks and could create negative-value lines. **Needs a test.**

## 7. Offline and device

No device identity, no revocation, no local storage of transactions in the screen (`localStorage` grep returned nothing relevant). Nothing to review yet.

## 8. Recommended actions in order

1. Server price and discount policy (F-01).
2. Idempotency and number counter (F-02).
3. Optimistic locking on stock; unique open session (F-03, F-10).
4. Use `POS_REFUND` for refunds; reason code; refund limit; separation of duties.
5. Input validation on quantity, price, discount, method.
6. Audit log for sale, price override, discount, void, refund, session open and close.
7. Cross-tenant and location tests.
8. Decide payment provider approach before touching card flows.
