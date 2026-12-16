# POS payment records — design (phase 1B-3)

Status: design only. No code changed by this document. Everything described is off by default.

## 1. Today (audit F-11)

- A sale has one `payment_method` and, for a split, a JSON text column of legs. `payment_ref` is free text.
- CARD, EFT, ACCOUNT and VOUCHER are labels. The sale completes at once; nothing checks a card terminal, a bank deposit, a credit limit or a voucher balance.
- A refund copies the original method onto the refund sale; no record ties a refund to the money it returns.
- There is no payment row to reconcile against a card settlement or a bank statement.

This phase does **not** add a card integration. OD-06 (provider) is open, and "start with externally recorded card payments" is the recommendation. It adds the **record** a payment provider would later write into.

## 2. Scope

In: one payment record per tender, written in the same database transaction as the sale; refund records tied to the original payment; a small status lifecycle; a read screen; per-tender totals that match the sale.

Out (and why):
- **Card terminal or gateway calls** — needs OD-06.
- **ACCOUNT sales to Invoicing** — needs OD-10.
- **VOUCHER and gift cards** — needs OD-11.
- **Settlement and bank reconciliation** — Phase 2 (a payment row makes it possible; it is not built here).
- **Ledger posting per tender** — OD-05. Today the session journal posts the full total to the cash account; a payment clearing account per tender is the right shape, and it changes ledger output, so it waits for your decision.

## 3. Data (one migration, re-runnable)

`pos_payments`:

| Column | Notes |
|---|---|
| id, tenant_id, version | optimistic lock |
| transaction_id | the sale or refund this belongs to |
| direction | `SALE` or `REFUND` |
| method | CASH, CARD, EFT (ACCOUNT and VOUCHER only once their decisions are made) |
| amount | positive, 2 decimals; for CASH it is the amount **applied** to the sale, not the amount tendered |
| amount_tendered | cash only; change = tendered − amount |
| provider | `MANUAL` today (the cashier recorded it) |
| provider_ref | card authorisation or EFT reference, as typed |
| status | `CONFIRMED`, `FAILED`, `REVERSED` (see section 4) |
| original_payment_id | refund rows only |
| session_id, till_id | copied from the sale, so cash-up and till reports need no join through the sale |
| created_by, created_at | |

Constraints: `amount > 0`; a refund row needs `original_payment_id`; unique `(tenant_id, provider, provider_ref)` **only where provider is not MANUAL** (a typed reference can repeat by mistake, and a unique index on it would refuse a real sale; for MANUAL it is a warning in the audit row, not a block).

Sales made before this change have no rows. A report that reads payments must say "from <date>" and fall back to the sale columns before it. No backfill: a backfill would invent provider facts for old sales (OD-16 spirit).

## 4. Lifecycle

`CONFIRMED` is the only state a MANUAL payment is created in (the cashier asserts it was taken). `REVERSED` is set when the sale is voided. `FAILED` is reserved for providers (a declined terminal attempt is recorded, the sale does not complete). A confirmed payment is never edited; refunds and voids add rows or flip the status once, audited. Sale statuses are unchanged in this phase; the bigger state machine in the architecture document comes later.

## 5. Rules (pure, unit-testable) — `PosPaymentRules`

- The legs of a sale sum to the sale total (the same check as today's split rule, moved here and shared).
- Cash leg: tendered ≥ amount; change = tendered − amount; non-cash legs have no tendered amount.
- Non-cash legs: a reference is **optional** (not required until you decide, P-2).
- Refund: each refund row's method defaults to the original payment's method; the sum of refund rows for an original payment never exceeds that payment's amount; a refund to a different method is allowed only with manager rights (default, ties to OD-09).
- Void: every payment row of the sale becomes `REVERSED` in the same transaction as the void.

## 6. Behaviour switch

`pos_settings.record_payments` (default false). Off: a sale writes exactly what it writes today. On: it also writes the payment rows, in the same transaction. Turning it on or off is audited and does not touch old sales. Existing flows (split JSON, `payment_ref`, cash-up) keep reading the old columns in this phase, so a payment-row bug cannot change a cash-up.

## 7. API

Additive: `GET /pos/transactions/{id}/payments` (POS_READ); the transaction response gains `payments` (empty when not recorded). No new write routes: payments are written by the sale, refund and void paths.

## 8. Patch plan

| Patch | Content | Behaviour change |
|---|---|---|
| 1B-3a (done in 0676; no screen toggle yet, so nobody can switch on a setting that does nothing) | Migration, entity, repository, `PosPaymentRules` with tests, the setting (not yet read by sales) | None |
| 1B-3b (done in 0677; the read route is separate, `GET /pos/transactions/{id}/payments`, instead of a field on the transaction response) | Sale writes rows when on; refund and void maintain them; read route; characterisation tests with the setting on and off | Only when on |
| 1B-3c (done in 0678 for the toggle and the receipt; the Z-report part was left out, see the changelog) | Payments shown on the transaction and receipt screens; "payments" total by method in the Z-report when recorded; settings toggle | Only when on |

## 9. Open points (defaults applied unless you say otherwise)

| ID | Question | Default |
|---|---|---|
| P-1 | Name of the setting and where it lives | `record_payments`, off, shown with the selling rules |
| P-2 | Must a card or EFT sale carry a reference? | No (optional) until you decide; OD-06 changes this when a terminal is chosen |
| P-3 | Refund to a different method than the original | Manager only |
| P-4 | Old sales | No backfill |
| P-5 | Ledger per tender | Not in this phase; decide with OD-05 |

## 10. Risks

- The sale method is one large transaction already; adding rows there must not widen what it locks. Rows are inserted, never updated, in the sale path.
- Rounding: the leg sum is checked in cents, not by comparing decimals with different scales (same bug class as the earlier split check).
- A refund against an old sale has no original payment row: the refund then writes a row with no `original_payment_id` and the rule "needs original" applies only when the original has rows.
