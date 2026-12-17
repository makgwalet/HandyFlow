# POS gift card, store credit and loyalty engine: audit and design (decision OD-11)

Status: audit and design only. No code changed. Written 2026-12-17.
Nothing here is a tax, accounting-standard or consumer-law opinion. Expiry rules, the treatment of unused balances and of points, and consent wording need the owner's accountant and legal adviser before production use.

## 1. What the owner decided (2026-12-17)

A **POS-owned** gift card and loyalty engine owns: card issue, activation, balances, partial redemption, expiry and cancellation; loyalty members and points; earn and redeem rules; promotional rewards; customer history; and liability reporting.
Issuing a card is **not revenue**. Outstanding balances are a **liability**. Accounting stays the authoritative ledger. The accounting treatment of points is **configurable**, with no assumed cash value.
Gift-card redemption, loyalty redemption and card payments recorded as authorised are **not allowed offline** (OD-15); offline sales may earn points once synced.

## 2. What exists today

| Question | Today | Where |
|---|---|---|
| Gift cards | **None.** No card, code, balance or register anywhere in the platform. | none |
| VOUCHER tender | Accepted as a payment method label. **Nothing checks it**: no instrument, no balance, any amount, any sale, by anyone who may sell. A voucher leg is stored as a payment row and that is all. | `PosSaleRules`, `PosPaymentRules` |
| Effect of a VOUCHER sale on cash | None. Voucher and account sales never join a shift, so the till's expected cash does not change, and the shift journal does not include them. | `PosCashUpRules.joinsSession` |
| STORE_CREDIT refunds | The refund route accepts `STORE_CREDIT`. The refund is stored, no cash moves, and **no balance is recorded for the customer**. Only an exchange (0696) uses it, because the paired sale takes the amount immediately. | `ProcessRefundRequest`, `processExchange` |
| Loyalty | **None.** The sale request mentions "loyalty discount" only as a comment on the transaction discount. CRM has lead scoring and consent records, not points. | `ProcessSaleRequest` |
| Customer link | Since 0701 a sale can carry a CRM customer, and 0702 shows history. A member can therefore be a CRM customer. | `PosCustomerPicker` |
| Ledger | One journal per closed shift: cash, revenue, VAT. No liability account, no per-tender lines. | `attemptSessionJournal` |

## 3. Findings

1. **VOUCHER is an unguarded way to ring a sale.** The till screen does not offer VOUCHER, but the server accepts it from any request, so anyone who can sell and can reach the API (or a changed screen) can record a sale as VOUCHER while the customer pays cash. Expected cash does not include it, so the cash-up shows no difference, and the money never appears in any report as takings against a drawer. This exists today. It is the most urgent item here and can be closed before any card engine exists (slice G0).
2. **Store credit has no balance.** A refund given as STORE_CREDIT is a promise with no record. The business owes the customer and nothing says how much.
3. **Voucher and card sales reach no journal.** Like account sales, the revenue of a VOUCHER-tendered sale is outside the shift journal. A real card engine must put redemptions into the journal against the liability, so it depends on the per-tender journal (F2) and on the clearing-account codes (Q4).
4. **Issuing a card must not be booked as sales.** Today a sale's total is posted as revenue. The sale of a gift card needs its own line type that is excluded from revenue and VAT and credits a liability account. That changes how the journal and the Z-report read a sale.
5. **A gift card code is a bearer secret.** Whoever has the code can spend it. It must be unguessable, stored so that a database copy does not reveal usable codes, masked on screens and slips, never written to logs, and protected against guessing (attempt limits).
6. **The card-number guard (0707) must not catch gift card codes.** A code should be entered in its own field and use a format that is not a 13 to 19 digit run, so it is not confused with a card number.
7. **Points have no cash value in the decision.** The engine needs a configurable "value of a point" that is empty by default, and a configurable accounting treatment that defaults to "none". Reports show points owed and, only when a value is set, their value.
8. **Refunds and loyalty interact.** A refunded sale must reverse the points it earned, in proportion, and a refund of a part paid by gift card must go back to a card (or to store credit), not to cash.

## 4. Design

### 4.1 Gift cards and store credit (one engine)

A **card** is a stored-value instrument: `GIFT_CARD` (sold or given) or `STORE_CREDIT` (issued by a refund, tied to a customer). Same balances, same redemption, same report.

`pos_cards`: id, tenant, kind, **code hash** and **last four** (the full code is shown once, at issue), status (`PENDING`, `ACTIVE`, `CANCELLED`, `EXPIRED`), face value, issued by and at, source sale or refund id, customer id (optional for a gift card, required for store credit), activated at, expires at (optional), cancelled by, reason and at, failed-lookup counter and lock time.

`pos_card_entries` (append-only; nothing is edited or deleted): id, card id, type (`ISSUE`, `ACTIVATE`, `REDEEM`, `RETURN_TO_CARD`, `ADJUST`, `EXPIRE`, `CANCEL`), signed amount, reference sale or refund id, reason, user, time, and a **unique idempotency key** (for example sale id plus card id plus type) so a retry cannot spend twice.
The balance is the sum of entries. A cached balance on the card row is updated under a row lock in the same transaction as the entry, and a check compares the cache to the sum.

**Rules (pure, tested without a database):**
- A card is spendable only when ACTIVE, not expired, and not cancelled.
- A redemption may be for any amount up to the balance (partial redemption); the rest of the sale is paid by other tender legs.
- A redemption above the balance is refused; the balance never goes negative.
- Cancelling needs a manager and a reason, writes a CANCEL entry for the remaining balance, and the balance becomes "cancelled" in the report, not silently dropped.
- Expiry writes an EXPIRE entry when the rule is run, never silently; the rule and its dates are configured by the owner (Q15).
- A refund of a sale part-paid by a card returns that part to the card (RETURN_TO_CARD) unless a manager chooses store credit.

**Selling a card:** a sale line of kind `GIFT_CARD_ISSUE` with an amount. It is excluded from revenue and VAT, paid by the ordinary tenders, and creates the card (activated when the sale completes, or on a separate step if the owner wants activation controlled).
**Redeeming:** a tender leg `GIFT_CARD` with the card code and amount, replacing the unchecked VOUCHER leg for new sales. Checked online only.
**Store credit from a refund:** the refund creates a STORE_CREDIT card for the customer for the refunded amount. The exchange (0696) is rebuilt on this so its voucher leg is a real redemption.

**Accounting:** issuing credits a gift-card liability account; redeeming debits it and the sale is recognised as revenue and VAT as normal; expiry and cancellation of unused balance follow the treatment the owner's accountant sets (Q16). POS posts these through the shift journal's per-tender lines (F2) with the account codes the owner configures (Q4). POS does not decide the accounting.

### 4.2 Loyalty

`pos_loyalty_members`: tenant, CRM customer id (one member per customer), status, enrolled at and by, **consent reference** (Q18), points balance cache.
`pos_loyalty_entries` (append-only): member, type (`EARN`, `REDEEM`, `REVERSE`, `EXPIRE`, `ADJUST`, `BONUS`), signed points, reference sale or refund, reason, user, time, unique idempotency key.
`pos_loyalty_rules`: earn rate (points per rand of qualifying spend), what qualifies (excluding gift card sales, optionally by category), redeem rule (points needed per unit of discount), minimum redemption, expiry months (optional), point value (empty by default), accounting treatment (default "none").
`pos_promotions`: dated multipliers or bonus points, with a name and an on/off flag.

**Rules:** a completed sale earns points once (idempotent per sale); a refund reverses the points of the refunded part; a redemption becomes a tender or discount of a stated amount recorded on the sale with the points spent; redemption is refused offline and by anyone without the right; points never go below zero. Offline sales earn when they sync (OD-15).

### 4.3 Reports

- Gift cards and store credit: outstanding balance in total, by age band, by kind; cards cancelled and expired in a period; movements for one card.
- Loyalty: points issued, redeemed, reversed, expired, outstanding; value of outstanding points **only when a point value is set**; promotions' effect.
- Customer history: a member's points and card movements beside their purchase history.

### 4.4 Controls

- Permissions: new `POS_CARD_ISSUE`, `POS_CARD_ADJUST`, `POS_LOYALTY_ADMIN` (names for the owner to confirm), each needing the seeding migration and the catalogue coverage test. Redeeming needs only `POS_SELL`.
- Failed code lookups are counted and the card is locked for a period after a number of misses.
- A manual balance adjustment needs approval and a reason, and is audited.
- A daily and a single-card maximum for issue and for balance, set by the owner.
- Every entry is audited. Codes never appear in logs or audit details.

## 5. Slices (each independently testable; off by default)

- **G0 (stop-gap, small):** a setting `restrictVoucherTender` (default off). On: a VOUCHER tender is refused by the server unless it comes from an exchange. **Built in 0714.** (Showing VOUCHER sales as their own line on the Ledger check is not done.) No card engine needed.
- **G1:** pure rules and tests for cards and the entry ledger (spendability, partial redemption, idempotency, cancel, expiry). **Built in 0741** as `PosCardRules` (nothing wired to a table, route or screen). Also covers return-to-card limits, manual adjustment (reason, second person, never below zero), issue limits (owner's values, none by default), the code format (`GC-XXXX-XXXX-XXXX`, 60 bits, never a 13 to 19 digit run), keyed-hash storage with last four only, and lookup lock after misses (limit and period are the owner's numbers, no default).
- **G2:** migration, entities, repositories for cards and entries, permissions. **Built in 0742** (V1350, `PosCard`, `PosCardEntry`, two repositories; nothing calls them yet). The database refuses edits and deletes of entries, a wrong-signed entry, a manual adjustment with no reason or no second person, a cancelled card with a balance, and store credit with no customer. The three permissions are seeded but granted to no role.
- **G3a (built in 0743):** the card service and routes: issue (service only, no route), activate, cancel, look up, and card settings (V1351). Off until the owner turns it on and the server has a code secret (`handyflow.pos.card-code-secret`). The lock on wrong codes is on the **caller** (a miss matches no card, so there is no card to lock), held in memory per server.
- **G3b (built in 0744, as a separate route, not a sale line):** `POST /pos/cards/sell`. Selling a card does **not** go through `processSale`, so sale totals, VAT, revenue, reports and the journal are untouched and a card can never count as revenue. Cash goes into the open drawer as a paid-in; card and EFT need the machine or bank reference. Not built: a numbered till slip (OD-13) and any ledger posting (F2, Q4).
- **G4a (built in 0745):** redeem as a tender (`GIFT_CARD` as the single method or a split leg, partial allowed). Stored as an ordinary VOUCHER payment with only the masked card as its reference. An exchange of such a sale is still refused. **G4b (built in 0746, with one limit):** a refund of a card-paid sale goes back to the card(s) that paid, and a void puts everything back; a refund bigger than the card part is refused whole (mixed refunds are not built).
- **G5a (built in 0747):** store credit from a refund, as a separate step after the refund (`POST /pos/cards/store-credit/{refundId}`). **G5b (not built):** rebuild the exchange's voucher leg on it, and use store credit when a card cannot take a refund back.
- **G6 (built in 0748):** the expiry run (manual only), replacing a lost card (cancel and re-issue), and the liability report with a proof. Cancel was built in G3a. 
- **G7 (built in 0753):** manual balance adjustment: one person asks, a different person approves, then the balance and an append-only ADJUST entry move together once.
- **L1 (built in 0749):** members and consent. **L2 (built in 0750):** the points ledger and earning on a sale. **L4 (built in 0751):** points taken back on a refund or void. **L6 (built in 0752):** the loyalty report. **L3, L5 not built:** redeem; promotions.
- **Depends on:** F2 (per-tender shift journal) and Q4 (clearing accounts) before cards touch the ledger; the tax model T1 and T2 for how a redemption is split into revenue and VAT.

## 6. Questions

- **Q15:** gift card expiry: none by default, or a default period? Default: no expiry unless the owner sets one; the setting exists, and nothing expires without a rule the owner has chosen.
- **Q16:** how do unused expired or cancelled balances appear in the accounts? Default: left to the accountant; POS records the entry and reports it, and posts nothing for it until a treatment is configured.
- **Q17:** value of a loyalty point? Default: none set; reports show points only.
- **Q18:** enrolment needs a recorded consent in CRM first? Default: yes, using CRM's existing consent record.
- **Q19:** physical pre-printed cards (batch of codes imported) or system-generated codes shown and printed at issue? Default: system-generated first.
- **Q20:** may G0 be built next as a stop-gap for the VOUCHER gap? Default: yes.

## 7. Not verified

Read from the code only; nothing was run. I did not confirm how the Z-report treats VOUCHER and ACCOUNT sales, or how Accounting would want a liability account configured.

- **G5b (built in 0754):** a refund of a gift-card sale can be given as store credit by asking for refund method STORE_CREDIT; the card is left alone and the value comes back as a new store-credit card through the existing issue step. Not built: an exchange of a card-paid sale or a gift card inside an exchange, and the mixed card-and-cash refund (G4c; needs the owner's decision between three options recorded in the changelog for 0753).

- **G8 (built in 0755):** a numbered till slip (GCS-000001 series) for every gift card sale, reprintable and audited. Not built: the card screens that show and print it, and a slip for store credit or a re-issue.

- **G9 (built in 0756):** the first gift card screens: sell a card (code shown once, slip shown and printed), check a balance, what is owed with the proof and a confirmed expiry run. Not built: the card settings screen, the adjustment queue screen, paying with a card on the sale screen, a refund-to-store-credit screen, loyalty screens.

- **G10 (built in 0757):** the card settings screen and the balance-change queue (ask from a looked-up card, approve or refuse). Not built: paying with a card on the sale screen, store-credit refund screen, cancel or replace a card from the screen, loyalty screens.

- **L7 (built in 0758):** loyalty screens: a customer's membership (find, enrol, points history, withdraw), settings (on, earn rate), and the points report. Not built: spending points (L3), promotions (L5), and showing points on the sale screen or slip.

- **G11 (built in 0759):** paying a whole sale with one gift card on the sale screen (a GIFT CARD button shown only when cards are on, a balance check, the code sent only inside the sale). Not built: part payment by card on the screen (the server already supports split legs), a gift card inside an exchange, and a store-credit refund screen.

- **G12 (built in 0761):** refund screen can give store credit for a card-paid sale, then issue the credit and show its code once. Not built: cancel or replace a card from the screen, a card inside an exchange, re-showing a lost code.

- **G13 (built in 0762):** cancel or replace a card from the Gift cards look-up. Not built: issuing a store credit later from a screen, a card inside an exchange, re-showing a lost code.

- **G14 (built in 0763):** a list of store-credit refunds that have no card yet, with an Issue button, and a guard that stops store credit being issued for an exchange refund. Not built: a card inside an exchange, re-showing a lost code.

- **G15 (0764), exchange of a card-paid sale: decided not to build a one-step exchange.** The two-step way already works: refund the sale (to the card, or as store credit), then sell the new items and pay with the card. One step would need the returned value split across cards and a new card leg in the exchange settlement, with real risk to the drawer and the card ledger for little gain. The refusal message now says how. A gift card as the *difference* payment in an exchange is the same: sell separately. Reverse this only if the owner asks for a one-step exchange.
