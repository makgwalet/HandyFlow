# POS: the three answers that unblock the rest (2026-12-17)

Everything buildable without these has been built (patches 0706–0759). Three items wait on you. Each has a recommended default; reply "Q4: yes", or give your own, and I build it.

## 1. Q4 — clearing accounts per payment method (unblocks F2: the per-tender shift journal and the gift-card ledger side)

**Question.** For each way a customer can pay, which ledger account should money sit in until it reaches the bank?

| Tender | Recommended default |
|---|---|
| Cash | the tenant's existing cash account (already used) |
| Card (recorded externally) | the tenant's existing card account (already used) |
| EFT | a new setting, **no account chosen** |
| Account sale | the debtors/receivables account Invoicing already uses |
| Gift card | a new setting, **no account chosen**; this is the liability account |
| Other / voucher | a new setting, **no account chosen** |

If a tender has no account, its shift is not journalled and the screen says so; it never guesses. **The accountant picks the codes**; I only build the settings.

**Until this is answered:** keep gift cards and loyalty off in any real business. Card-paid sales and card-sale cash do not match the ledger yet.

## 2. Q17 — what is a loyalty point worth? (unblocks L3: spending points)

**Recommended default: no value set.** Points are earned and reported but cannot be spent. If you want spending, I need one number (for example "100 points = R1") and whether a point may be spent on any item or only part of a sale. That number would be a business setting, off until you set it; nothing is invented.

## 3. L5 — what is a promotion? (unblocks promotions)

The design only says "dated multipliers or bonus points, with a name and an on/off flag". Please give one example in your words, such as "double points on Saturdays" or "500 bonus points on first purchase". Recommended first version: **a dated points multiplier**, applied when a sale is earned, shown on the report, nothing else.

## Not decisions, but still yours to do

Run the Maven and front-end tests, start the app so Flyway applies V1317–V1356, set `handyflow.pos.card-code-secret` in your secrets store (never in the repository), and look at the Gift cards, Loyalty and till gift-card screens in a test business.

---

## 4. Offline selling (added in 0767): five answers, two of them need your numbers

Offline stays off until these are answered. O1 (a durable id on every sale) is already built and needs nothing. Full background is in `POS_OFFLINE_UPDATE_2026-12-17.md`.

| # | Question | Recommended answer | Needs a number from you? |
|---|---|---|---|
| **Q22** | The offline allowance: the most one till may sell while disconnected (a total in rand and a count of sales) | **No recommended figure.** To pick it, take your busiest day's cash takings per till and the longest outage you have actually had, and allow a little less than their product. | **Yes** |
| **Q24** | How old may the last price download be before offline selling stops? | **No recommended figure.** Choose by how often prices change: if prices rarely change in a week, a few days is reasonable; if they change daily, one day. | **Yes** |
| **Q21** | Slip numbering offline: each till gets a reserved block of numbers (printed as the slip number), or the slip shows a local id and the `POS-` number is given at sync | **A reserved block per till**, because you asked for a numbered slip on every sale | No |
| **Q23** | Are percentage discounts allowed offline? | **No** (price changes are not allowed offline, and a discount is one) | No |
| **Q25** | May a shift be closed from another device while a till still holds unsent sales? | **Yes**, and the late sales go to a manager's exception list instead of the closed totals | No |

What I can build with only Q22 and Q24 answered: the settings, the device register, the price download and the sync rules (O2 to O4). The till queue and screens (O5 onward) also need Q21 and Q23.

No legal or tax claim is made about an offline slip or its numbering; that needs the same practitioner approval as the rest of OD-13.

## Everything waiting on you, in one list

1. **Q4** clearing-account codes (accountant), unblocks the ledger side of gift cards, and the gate for turning cards and loyalty on.
2. **Q17** what a loyalty point is worth (or confirm none).
3. **Promotions:** one example in your words.
4. **Q22 and Q24:** the offline allowance and the price-download age limit; **Q21, Q23, Q25** can be "as recommended".
5. **Q8** where credit limits live (unblocks the account-sale credit check).
