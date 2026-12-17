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
