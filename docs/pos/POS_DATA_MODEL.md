# POS — data model

## 1. Existing model (from `V41`, `V55`, `V219`)

| Table | Purpose | Key constraints | Concerns |
|---|---|---|---|
| `pos_transactions` | Sale and refund header (refund = row with `original_transaction_id`) | unique `(tenant_id, transaction_number)`; status DRAFT, COMPLETED, VOIDED, REFUNDED; payment CASH, CARD, EFT, ACCOUNT, SPLIT, VOUCHER | One status field for everything; no client key; no payment rows; split stored as JSON text; `journal_entry_id` is set by no code |
| `pos_transaction_items` | Lines with snapshot of name, SKU, qty, unit price, VAT rate and amount, discount | none beyond keys | Good snapshot; no transaction-discount allocation; no cost snapshot (margin impossible) |
| `pos_cash_sessions` | Shift: float, expected, variance, totals | unique `(tenant_id, session_number)`; index on OPEN is **not unique** | Tenant-wide; no till, cashier-per-session rule, no cash movements |
| `pos_stock_items` | Quantity on hand per catalogue item | unique `(tenant_id, catalogue_item_id)` | Duplicates `sc_inventory`; no version column, no location |
| `pos_stock_movements` | Every stock change with before and after | CHECK on type | No unique reference, so a retried event can post twice; not append-only |
| `pos_stock_adjustments`, `pos_adjustment_items` | Stock count corrections (DRAFT, APPLIED) | unique number | Duplicates `sc_stock_counts` |
| `pos_purchase_orders`, `pos_purchase_order_items` | Purchase orders and receiving | unique number | Duplicates `sc_purchase_orders`, goods receipts |
| `pos_settings` | Cash variance tolerances and critical levels | unique tenant | Only setting |

Catalogue columns added for POS: `catalogue_items.barcode`, `sku`, `vat_exempt`.

## 2. Gaps in the model

1. No place for a client idempotency key, device, till, location or cashier session.
2. No payment table, so tender, provider reference and settlement cannot be modelled (split JSON only).
3. No refund-to-payment link, no return reason or disposition.
4. No cost snapshot on lines, so margin reports must guess.
5. No outbox or sync tables; no audit table.
6. Stock and movement tables are mutable and unversioned.
7. Check constraints allow COMPLETED rows to be updated by any code path (no trigger).

## 3. Proposed model (conceptual; names for discussion)

Phase 1 hardening adds columns only; later phases add tables. Every table carries `tenant_id` and a tenant-first index.

### 3.1 Phase 1A: safe additions to existing tables

| Change | Why |
|---|---|
| `pos_transactions.client_key VARCHAR(64)`, unique `(tenant_id, client_key)` where not null | Duplicate-submit protection (F-02) |
| Number allocation through a counter row (`pos_counters`: tenant, kind, last value) updated with `UPDATE … RETURNING` | Replaces max+1 (F-02) |
| `pos_stock_items.version BIGINT` (and `@Version`) | Optimistic locking (F-03) |
| Unique partial index `(tenant_id) WHERE status='OPEN'` on `pos_cash_sessions` | One open session (F-10); later per till |
| `pos_transactions.cash_session_id` set for **every** sale and refund opened in a session (not only cash) | Fix F-05 |
| `pos_transaction_items.cost_price`, `list_price`, `price_source` | Margin and "why this price" |
| `pos_transactions.txn_discount_amount` and VAT allocated per line | Fix F-07 |
| `pos_stock_movements` unique `(tenant_id, reference_type, reference_id, stock_item_id, movement_type)` | A retry cannot move stock twice |
| `pos_activity_log` (append-only, trigger) | F-13 |

### 3.2 Phase 1B and later

| Group | Tables |
|---|---|
| Location | `pos_location` (maps to a stock location), `pos_till`, `pos_device` |
| Shift | `pos_shift` (till, cashier, float), `pos_cash_movement` (drop, paid-out, add, refund), `pos_cash_count` (blind count) |
| Payment | `pos_payment` (sale, tender, amount, status, provider, provider_ref, unique), `pos_payment_attempt`, `pos_payment_refund` |
| Return | `pos_return`, `pos_return_line` (reason, disposition) |
| Pricing | `pos_price_list`, `pos_price_list_item`, `pos_promotion`, `pos_promotion_application` |
| Loyalty | `pos_gift_card`, `pos_gift_card_txn`, `pos_loyalty_txn` |
| Integration | `pos_outbox` (event, sale id, status, attempts, next_try), `pos_sync_batch`, `pos_sync_conflict` |
| Reconciliation | `pos_reconciliation`, `pos_reconciliation_item` |
| Config | `pos_configuration` (versioned, by location), `pos_posting_map` |

### 3.3 Rules

1. Completed financial rows are immutable: a trigger refuses update of amounts and lines on COMPLETED, VOIDED and refund rows; correction is a reversal.
2. Movements, payments, activity and outbox sent-rows are append-only.
3. Reports read projections or indexed aggregates, never load years of rows.
4. Migrations are re-runnable and tested twice on a scratch schema, with each refusal exercised.
5. Existing data: set `client_key` null; backfill `cash_session_id` for historic non-cash sales is **not** attempted (no safe link); document the gap in the posting report.

### 3.4 Stock migration (if OD-01 chooses Supply Chain)

1. Add a stock facade in Supply Chain. 2. Dual-write behind a flag per tenant. 3. Copy balances and open movements into `sc_inventory` with an opening movement. 4. Compare. 5. Switch POS reads. 6. Retire POS stock endpoints after one release. Never run both as sources of truth for a tenant.
