# POS exchanges — design (Phase 2D, remaining part)

Status: design in patch 0695. **X1 (server) built in 0696** on the defaults below; see "What changed when it was built" at the end. Screen (X3) built in 0697.

## Why this is a design first

Today an exchange is two separate acts: a refund of the old item, then a new sale of the new one. That works, but the till has no record that the two belong together, the customer sees two receipts and two payments, and the cash drawer can be moved twice for what is really one small difference. A linked exchange fixes that. It must also stay inside the standing rules: POS owns shop sales only, no second ledger, no change to ledger output until OD-05 is decided, and a business that changes nothing sees nothing.

## What I propose

**An exchange is one request that creates the same two records POS already creates, plus a link.**

- Reuse `processRefund` for the returned lines and `processSale` for the new lines, in one database transaction. No new sale or refund engine, so every existing rule (refund limits, disposition, stock checks, rounding, audit, posting status) applies unchanged.
- Add one nullable column `pos_transactions.exchange_id` (UUID). Both the refund row and the new sale row get the same value. Nothing else changes on existing rows, and old rows stay empty.
- Settlement is by the **difference** between the two totals, worked out by a small pure rule class (`PosExchangeRules`, javac-checked like the others).

| New total vs returned total | What the customer does | What is recorded |
|---|---|---|
| New is higher | Pays the difference by cash, card or EFT | New sale paid with the difference; the refund side settled by "exchange credit" |
| New is lower | Is refunded the difference by the chosen method | Refund pays out the difference only; the sale side settled by "exchange credit" |
| Equal | Nothing changes hands | Both sides settled by exchange credit; no cash moves |

**Exchange credit is not cash.** The return side is settled by exchange credit instead of paying the full returned amount out. The sale side is settled by the same credit instead of taking the full amount in. The drawer therefore only ever moves by the net difference, so expected cash, the Z-report and the cash-up stay right without new cash rules.

## What this does to numbers people already read

- **Sales reports (2A):** the new sale counts as a sale and the return as a refund, as now. Gross and net are both correct; the exchange shows as a sale plus a refund of similar size. I would add an "exchanges" count beside them, not change the totals.
- **Margin (2E):** unchanged. The refund copies the original's cost; the new sale takes cost at its own time.
- **Cash-ups and reconciliation (2F):** the per-tender check must treat exchange credit as a non-cash tender that nets to zero on the pair. This needs one new finding rule and a test; I would add it in the same patch as the server work.
- **Stock:** the returned item goes back (or damaged) exactly as a refund does today; the new item is issued as a sale. If the new item is out of stock, the refusal rule (OD-08) stops the whole exchange, so nothing is half done.

## Safety rules

- All-or-nothing: if the sale side is refused, the refund side is rolled back too.
- Idempotent by a client key on the exchange, so a retried request returns the first result instead of doing it twice.
- Same permissions as today: the person needs POS_SELL and POS_REFUND. A line marked DAMAGED follows the 2D rule. Approval (OD-09) is not built, so no new approval is invented here.
- A voided exchange is voided as two records, as today; I would not add a single "void exchange" action until you want one.
- Signed or closed records are never edited; the pair is new rows only.
- The receipt shows both parts and the single net amount. It stays a plain receipt (OD-13 undecided), so no tax-invoice claim.

## What stays out

- No store credit balance or gift cards (needs the voucher engine, OD-11).
- No price differences beyond the current prices (price lists and quantity breaks are OD-02).
- No ledger posting for exchange credit. The session journal today posts totals by session; whether the pair posts net or gross is part of OD-05.
- No approval step for exchanges above a value (OD-09, OD-07).

## Slices, if you say go

| Slice | What | Needs |
|---|---|---|
| X1 server | `PosExchangeRules`, V-migration for `exchange_id`, `POST /pos/transactions/{id}/exchange` (POS_SELL and POS_REFUND), setting `exchanges` (default off), tests, permission-table row | Your answers below |
| X2 reconciliation | Exchange-credit rule in the 2F check; "exchanges" count on 2A | X1 |
| X3 screen | "Exchange" button in the transaction view, two-step dialog (items back, items out), single payment line for the difference | X1 |

## Points for you

- **X-1:** Build it as a single request that reuses refund and sale (proposed), or leave exchanges as refund-then-sale and only add a visible link between the two?
- **X-2:** Exchange credit as a non-cash tender that nets to zero (proposed), or settle by just the difference with no credit tender (simpler, but the sale and refund then show payments that do not match their own totals, which weakens the per-tender check).
- **X-3:** Allow exchanges only for sales still within a number of days, and if so how many? I will not pick the number (OD-07); the default is no limit.
- **X-4:** Only the original till or any till in the same store?
- **X-5:** Exchanging an item bought on account (OD-10) is refused until OD-10 is decided (default).

## Tests planned

`PosExchangeRules` (difference, direction, rounding, the equal case), a Mockito service test for all-or-nothing and idempotency, the permission row, a scratch-Postgres run of the migration twice, and front-end tests for the dialog's difference maths.

## What changed when it was built (0696)

- **No new tender and no reconciliation change (X2 dropped).** Instead of a new "exchange credit" tender, the returned side is a refund by the existing **STORE_CREDIT** method (never cash), and the sale takes that amount as a **VOUCHER** leg of a SPLIT sale (also never cash), plus the difference by CASH, CARD or EFT. Cash-up, the Z-report and the per-tender checks already treat these as non-cash, so none of them changed. The VOUCHER label is borrowed: there is still no voucher engine (OD-11), and the exchange id on both rows is what tells an exchange apart.
- **A cheaper exchange is refused** with a plain message (refund on its own, then sell). Paying out only the difference needs a refund that is part credit and part cash, which the refund code cannot do yet.
- Only a sale can be exchanged (not a refund), and not an account sale (X-5). No day limit (X-3). Any till (X-4 default, not enforced either way).
- The "refund goes back the way it was paid" check is skipped for exchanges only. A plain store-credit refund by a non-manager is still refused (tested).
- Retries: there is no client key of my own; the route relies on the platform's existing idempotency header like the other POS routes. The platform's idempotency filter is path-agnostic (checked in `IdempotencyKeyFilter`) and the screen sends the header, so the new route is covered when the screen is used.
- **Not checked, and the reason the setting is off by default:** how the session journal posts an exchange (the VOUCHER leg and the net-refund option). That is OD-05.
