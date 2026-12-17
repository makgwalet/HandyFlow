# POS — decisions of 2026-12-17 and what each one changes

The owner answered every open decision on 2026-12-17. The answers are recorded in `POS_OPEN_DECISIONS.md`. This document turns each into work: what exists today, what has to be built, in what order, and where a decision meets something I found in the code that the answer did not foresee. Nothing here is built yet (patch 0705, documents only).

## Four things the answers did not foresee

1. **OD-07 and OD-09 are about stock counts, and Supply Chain has no stock-count workflow.** I found no stock count, blind count or variance approval in Supply Chain; the message POS shows a switched tenant ("use stock counts in Supply Chain") points at something that does not exist yet. The approved rule (R500 per count line, absolute variance at valuation cost, counter cannot approve their own count, blind counts hide expected quantity) therefore needs a **new Supply Chain feature**, not a POS change. The repo already has a separation-of-duties checker (`SeparationOfDutiesChecker`) used for requisitions, which fits "the counter cannot approve". Permission naming: the repo uses `SCM_*`, so I propose **`SCM_VARIANCE_APPROVE`** in place of `SUPPLY_CHAIN_VARIANCE_APPROVE` (a new permission needs a V590+ migration and passes `AuthorityCatalogueCoverageTest`).
   **My earlier 2C (blind count and variance approval on the till's cash drawer) is not answered.** R500 was set for stock lines. I will not reuse it for cash-up variance without your word. See question Q1.
2. **VAT-inclusive by default meets "behaviour-preserving".** Today POS adds VAT on top of the price. Making inclusive the default for every tenant would silently change what existing shops charge. My reading: **inclusive is the default for new tenants; existing tenants keep today's arithmetic until a manager switches them** (a per-tenant setting, as OD-02 itself says). Q2 asks you to confirm.
3. **"Payment capability owns allocation" (OD-12) has no home in this repo.** I found no payments module or payment facade; POS has its own payment records, Fuel has its own. OD-12 cannot be built until that capability exists. It stays recorded as a rule: POS and Fuel supply references and amounts and never decide the split.
4. **A real gap in the financial-posting guarantee (your P-1 qualification).** The shift journal is idempotent, failures go to Accounting's queue, and a failed post shows on the manager banner with a repost button. But the post happens right after the session closes, and the needs-attention list shows only sessions marked FAILED. If the application stops between closing a session and attempting its post, that session has no status and nobody is told. Closing that gap is the first thing I would build for OD-05 (slice F1 below).

## Decision by decision

| Decision | Today | What has to be built | Depends on |
|---|---|---|---|
| **OD-16** reconciliation report, then accountant-approved catch-up | Nothing lists unposted sales | **R1:** read-only report: sales that should have reached Accounting, not posted, by tender, existing invoice and journal references, suspected duplicates, by shift and accounting period. **R2 (later):** a catch-up batch that an accountant reviews, confirms the period, verifies no duplicate, approves and authorises; keeps original sale date and posting date apart. Never automatic. | R1 none. R2 needs OD-05 posting model |
| **OD-06 / OD-14** manual card recording, browser printing, keyboard-wedge scanners | Payment records and external card references exist; browser print exists | **C1:** refuse a card reference that looks like a card number (13 to 19 digits, spaces and dashes ignored) so full card numbers are never stored; capture reference, amount, tender, cashier, time (already recorded). **C2:** a small payment-provider interface so a terminal can be added later without rewriting sales (design note, no provider). Cash drawer, terminal APIs, printer SDKs deferred. | none |
| **S-2** PRODUCT, CONSUMABLE and no-type count as stock; explicit tracking flag | Stock is decided by catalogue type; POS stock items have their own `track_stock` | **S1:** admin report of catalogue items with no type that are in stock use, for correction. **S2:** an explicit inventory-tracked property on the catalogue item, initialised to tracked for existing no-type items, checked by the stock facade. S2 touches the Catalogue module, so it needs a short audit first. | none for S1 |
| **OD-05** one journal per shift, each tender separate, idempotent, controlled corrections, cost of sales after the switch | One session journal with totals; account codes per tenant; idempotent by key; failure queue | **F1:** make "closed but never attempted" visible and retryable (gap 4). **F2:** per-tender journal lines with clearing accounts, plus discounts and returns lines, behind a setting so existing postings are unchanged; difference lines when tender totals and settlements disagree (never hidden). **F3:** account sales and gift-card redemption lines when those exist. **F4:** cost of sales and inventory from Supply Chain movements, after the stock switch. | F1 none; F2 your account codes; F4 stock switch |
| **OD-02** VAT-inclusive retail, configurable per tenant, tax categories, effective dates, price lists | POS adds VAT on top; one rate from the platform's VAT provider | A tax model with price components stored separately (net, VAT, gross), per-product tax category (standard, zero-rated, exempt), effective dates and VAT-inclusive or exclusive price lists. **POS must not own a tax engine** (standing rule), so this belongs in Catalogue or Accounting and POS consumes it. Needs an **audit of what Catalogue and Accounting already hold** before design. Promotions and quantity breaks come after it. | audit, then design |
| **OD-10** account sales through CRM and Invoicing | An ACCOUNT tender exists with no credit check and no invoice | Design: customer required (the till's customer link is built), credit status and limit read from CRM, rules and a reasoned, approved override, one invoice per sale with the invoice reference stored on the sale and a retry that cannot create a second invoice, no balance kept in POS, refunds through credit notes. Needs an audit of what CRM and Invoicing expose. | audit, then design |
| **OD-11** POS-owned gift card and loyalty engine | Nothing; a VOUCHER label is borrowed by exchanges | Design: card issue and activation, balance, partial redemption, expiry and cancellation, member and points, earn and redeem rules, history, liability report. Issue is **not revenue**; outstanding balances are a liability reported to Accounting; points' accounting treatment configurable and no assumed cash value. Posting waits on F2 and F3. | OD-05 F2/F3 for posting |
| **OD-13** numbered till slip, tax invoice on request | Receipts exist; optional stored receipts and reprint log | Numbered slip for every sale; "request tax invoice" creates the invoice through Invoicing, linked to the sale and slip, never twice. **No claim of tax compliance**: the exact format, numbering and rules need a South African tax practitioner's approval before production. | Invoicing audit |
| **OD-15** cash-only offline | `POS_OFFLINE_RESILIENCE_PLAN.md` written earlier, nothing built | Update the plan to the approved scope (cash only, last-synced prices, a configurable offline allowance, unique local ids, queued sales and stock movements, duplicate-proof upload, stale-stock flag, nothing posted as authoritative until synced; no account, card, gift-card, loyalty-redemption, credit-override or price changes offline). Large; a design and a spike before any build. | OD-05 shape |
| **OD-07 / OD-09** R500 variance approval on stock counts | No stock counts in Supply Chain | **V1:** design a Supply Chain stock count (blind, counter cannot see expected, lines recording expected, counted, variance, valuation basis, amount, reason, approval; at R500 or more a manager with `SCM_VARIANCE_APPROVE` other than the counter approves; rejected variances go back for investigation and never adjust stock silently; suspected theft, fraud, repeated variance or controlled items need review at any value). **V2:** build it. This is a Supply Chain change; POS's switched-tenant message should then point to it. | Q1, Q3 |
| **OD-12** payment capability owns allocation | No such capability in the repo | Nothing to build in POS. Recorded as a rule; revisit when the capability exists. | that capability |
| **OD-17** AI paused | Paused | Nothing. No AI dependency in checkout, pricing, payments, stock deduction, refunds or reconciliation. | none |

## Order I propose

1. **R1** reconciliation report (read-only, nothing depends on it).  **Done in 0706** (by shift and tender; invoice references and duplicates are not available to POS, and the screen says so).
2. **C1** card-number refusal. **Done in 0707** (the provider-interface note, C2, is not written).
3. **F1** closed-but-never-attempted journals made visible. **Done in 0708.**
4. **S1** no-type stock items report. **Done in 0709** (S2, the explicit property, still needs a Catalogue audit).
5. Audits and designs, one at a time: Catalogue and Accounting tax (OD-02), CRM and Invoicing (OD-10 and OD-13), Supply Chain stock count (V1), gift card and loyalty (OD-11), offline (OD-15).
6. **F2** per-tender shift journal, once you give me the clearing-account codes (Q4).

## Questions (defaults apply if you say nothing)

- **Q1:** Does the R500 threshold also apply to the **till's cash variance** at cash-up? Default: no, cash variance approval stays unbuilt until you give a figure.
- **Q2:** VAT-inclusive for new tenants, existing tenants unchanged until switched. Default: yes.
- **Q3:** Build the stock count in Supply Chain with permission `SCM_VARIANCE_APPROVE` (repo naming) instead of `SUPPLY_CHAIN_VARIANCE_APPROVE`. Default: yes.
- **Q4:** For F2: account codes for each tender's clearing account (cash, card, EFT, account, gift card, other). Default: I use the tenant's existing cash and card codes and add settings for the rest, none chosen by me.

**Update 0710:** the tax model audit and design is `POS_TAX_MODEL_AUDIT.md` (OD-02). It adds questions Q5 to Q7.

**Update 0711:** the account sales and tax invoice audit is `POS_ACCOUNT_SALES_AND_TAX_INVOICE_AUDIT.md` (OD-10, OD-13). It adds questions Q8 to Q11 and records that account sales currently reach no invoice and no journal.

**Update 0712:** the stock count and variance approval design is `POS_STOCK_COUNT_VARIANCE_DESIGN.md` (OD-07, OD-09). It adds questions Q12 to Q14 and records that `inventory/opening` bypasses the control.

**Update 0713:** the gift card, store credit and loyalty design is `POS_GIFT_CARD_LOYALTY_DESIGN.md` (OD-11). It adds questions Q15 to Q20 and records that the VOUCHER tender is unguarded today.

**Update 0715:** the offline update is `POS_OFFLINE_UPDATE_2026-12-17.md` (OD-15). It adds questions Q21 to Q25.

**Update 0716:** the financial posting review is `POS_FINANCIAL_POSTING_REVIEW.md` (P-1 qualification, OD-05, OD-16). It adds questions Q26 to Q28.
