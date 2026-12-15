# POS — engine architecture

Principle (from the brief, kept): **one transaction engine, several operating profiles, no second ledger.** This document says, for each engine, what exists in HandyFlow today, who must own it, and what POS must add. It proposes; nothing here is built.

## 1. Reuse or extend, engine by engine

| Engine | Exists in the platform? | Owner | POS action |
|---|---|---|---|
| Transaction | Partly: `PosService.processSale` mixes cart, pricing, tax, payment, stock and totals in one method | POS | **Rebuild as a state machine** with separate sale, payment, fulfilment, refund and sync statuses |
| Cart | No (client-side) | POS | Server cart/draft: items, holds, resume, expiry |
| Pricing | No | New shared engine (`pricing`), POS first user | Phase 1 needs only "server price from Catalogue + permitted override"; price lists and promotions come later |
| Tax | `VatRateProvider` only supplies a rate | Shared | Extend with category (standard, zero, exempt), inclusive/exclusive, rounding rule; POS must not compute VAT itself |
| Payment orchestration | **No payments module** found; invoicing records payments for invoices | New `payments` capability, shared with Invoicing | POS creates `pos_payment` with lifecycle; provider integrations come through an interface. POS does not become a card processor |
| Receipt and invoice | `InvoicingFacade` exists | Invoicing | Account sales and tax invoices through Invoicing; till slip stays POS |
| Stock | **Supply Chain** has `sc_inventory`, movements, transfers, counts, goods receipts. It exposes `SupplierFacade` only, no stock facade | Supply Chain | Add a stock facade (reserve, issue, return with idempotent reference); retire POS stock tables after migration (§3) |
| Till and shift | `pos_cash_sessions` | POS | Rebuild around till, cashier, cash movements |
| Identity and permission | IAM, tenant permissions | IAM | Add granular POS permissions and scope (location, till) |
| Branch and location | Not a platform concept for POS; Supply Chain has stock locations | Shared with Supply Chain | One location model; a POS location points at a stock location |
| Audit and evidence | `AuditTrailFacade` (used by the auditor module) | Audit | Call from every money-changing action |
| Notification | `NotificationService` (used today) | Notifications | Keep |
| Reconciliation | Accounting bank reconciliation exists | Accounting | POS supplies expected totals per till and tender; Accounting matches settlements |
| Returns | Partly inside `PosService` | POS | Extract with reason codes and disposition |
| Customer and loyalty | CRM | CRM | Link only; loyalty ledger is new and small, owned by POS-Loyalty |
| Workflow and approval | `ApprovalEngineService` (rules, submit, act on step) | Approvals | Use for discount, refund, price and till-reopen approval |
| Offline sync | None | POS | Device queue, idempotent upload endpoint |
| Reporting | Query methods in repository | POS | Read projections, not entity loads |
| Integration and events | Posting keys and `postOnceOrRecord` in Accounting; no general outbox seen in POS | Shared | Transactional outbox for stock and ledger events |

## 2. Target shape

```
POS screens (cashier / management)
        │
POS application layer: CartService · SaleService · PaymentService · ReturnService · TillService
        │
POS rules (pure classes): PriceRules · TaxRules · SaleStateRules · RefundRules · CashRules · ApprovalPolicy
        │  one DB transaction per sale: sale + lines + payments + outbox rows
Outbox ──► Stock facade (Supply Chain)      idempotent, by sale id
       ──► Accounting facade                  idempotent, by sale id and event type
       ──► Invoicing facade (account sales)
       ──► Notifications / Tasks
```

The same sale service serves the counter, mobile and, later, Fuel shop sales. POS owns the sale and its state; each downstream module owns its own record, linked by id.

## 3. Stock: the decision that shapes everything

POS today keeps its own stock (F-04). Options:

| Option | What it means | Risk |
|---|---|---|
| A. Keep POS stock, sync to Supply Chain | Two balances plus a sync job | The duplication the brief forbids; drift |
| **B. Supply Chain inventory is the only balance; POS calls a stock facade** | Migrate each tenant's `pos_stock_items` into `sc_inventory`, then retire the POS stock screens and tables | Migration, and Supply Chain must support light tenants (a spaza shop with no procurement) |
| C. Move shared stock into a new `inventory` module used by POS and Supply Chain | Cleanest model | Largest change |

Recommendation: **B, with Supply Chain's inventory usable without purchasing features**, because it follows "POS must not own stock" and avoids a third module. This needs your decision (see open decisions OD-01). Until then POS stock stays as is and gets the concurrency fix only.

## 4. Sale lifecycle

Separate statuses (the brief's advice), none derived from another:

| Status | Values |
|---|---|
| Sale | DRAFT, HELD, SUBMITTED, COMPLETED, VOIDED |
| Payment | NONE, PENDING, PARTIAL, PAID, FAILED, REFUND_PENDING, REFUNDED |
| Fulfilment | NONE, RESERVED, FULFILLED, PARTIAL, BACKORDER |
| Refund | NONE, PARTIAL, FULL |
| Sync | LOCAL, QUEUED, SYNCED, CONFLICT |

Rules: COMPLETED needs payment policy satisfied; a completed sale is never edited, only reversed; every transition writes an audit row; `PAID` and `COMPLETED` are different.

## 5. Idempotency and events

- Client sends a sale key; stored as a unique `(tenant_id, client_key)` on the sale. The platform `Idempotency-Key` filter is a second guard.
- Payment: unique `(tenant_id, provider, provider_ref)`.
- Stock and ledger events: unique `(tenant_id, event_type, sale_id)` so a retry cannot create a second movement or journal.
- Failed downstream events stay in an outbox table with attempts and next retry, visible on a POS health screen. Nothing is dropped silently (today's missing-account path does drop, F-06).

## 6. Accounting postings

Derived from configuration, not constants: revenue and output VAT by tax category, payment clearing account per tender, cost of sales and inventory from the stock event's cost, rounding account. One journal per sale event or per till session (a setting), always from completed sale lines and including refunds. Accounts come from a POS posting-map setting per tenant.

## 7. Fuel and mobile

Fuel keeps pumps, tanks and nozzles. A forecourt shop sale is a normal POS sale; if a pump sale is paid in the same payment, the payment is allocated to two documents (POS sale and Fuel delivery) without a second payment row. Mobile POS calls the same service with a device id.
