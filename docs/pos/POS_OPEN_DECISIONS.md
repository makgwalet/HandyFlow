# POS — open decisions

## Answered (2026-12-16)

| ID | Answer |
|---|---|
| OD-01 | Yes: Supply Chain inventory is the only stock balance for a tenant once that tenant is switched |
| OD-08 | Refuse a sale that would take stock below zero by default; per-tenant override |
| S-1 | One default store location per tenant for now |
| S-6 | POS stock tables stay read-only after a switch and are not dropped in this phase |

The rest of the list below is still open.

Decisions only the owner can make. Each shows my recommendation and what it changes. Items from the brief's own list are included.

| ID | Question | Recommendation | Effect |
|---|---|---|---|
| OD-01 | **Stock ownership.** Should Supply Chain inventory be the only stock balance, with POS calling it (option B in the architecture document)? | Yes, and make Supply Chain usable without procurement features | Decides the size of Phase 1B; today two balances exist |
| OD-02 | **Are catalogue prices VAT-inclusive for retail?** POS adds VAT on top of the price today | Support both per tenant; default inclusive for retail | Changes the sale arithmetic, receipts and the ledger split |
| OD-03 | **Price override policy.** Who may sell at a price other than the catalogue price, and up to what discount without approval? | Cashier: none; supervisor: configurable | Phase 1A-2 |
| OD-04 | **Rollout of refused actions.** Turn the new refusals on for existing tenants at release, or per tenant when you choose? | Per tenant setting, on for new tenants | Avoids surprising live shops |
| OD-05 | **Ledger posting model.** One journal per shift, or per sale? Cost of sales and inventory posting now or after stock moves to Supply Chain? | Per shift; cost of sales after OD-01 | Phase 1A-10 |
| OD-06 | **Payment providers.** Which providers and terminals first (Yoco, iKhokha, other)? Does a payment capability already exist outside this repo? | Decide by customer demand; start with externally recorded card payments | Phase 1B payments; no card work until chosen |
| OD-07 | **Prices.** The brief's tier prices (R149 to R1,499, add-ons) are hypotheses. The module row today is R399 per month. | Keep the current price until you decide; build limits (tills, users) as configurable usage limits first | Entitlements; I will not set prices |
| OD-08 | **Negative stock.** Allow selling below zero by tenant, category or product? | Configurable, default refuse | Sale rule |
| OD-09 | **Refund without receipt, own-transaction refund, approval chain.** | Off by default; manager only; maker-checker on | Policy table |
| OD-10 | **Account sales.** Should an ACCOUNT sale create an invoice and check credit through Invoicing/CRM? | Yes | Integration |
| OD-11 | **Voucher and gift card.** Build in POS or in a shared capability (Marketing, Accounting liability)? | Small POS-owned engine with liability reporting | Phase 3 |
| OD-12 | **Fuel shop link.** Which side allocates a combined fuel-and-shop payment? | Payment capability allocates; Fuel and POS keep their own records | Phase 4 |
| OD-13 | **Receipt as tax invoice.** Does the business need till slips only, or abridged tax invoices at the till? Needs tax advice | Slip plus invoice on request | Receipt engine |
| OD-14 | **Hardware.** Which printers, scanners and cash drawers must work on day one? | Browser printing and keyboard-wedge scanners first | Phase 1B |
| OD-15 | **Offline.** Is cash-only offline enough for the first release? | Yes | Phase 3 |
| OD-16 | **Historic data.** Sales made before this change that never reached the ledger (non-cash) — report only, or post a catch-up? | Report first, catch-up only with accountant approval | Data repair |
| OD-17 | **AI.** Stays paused for POS? | Yes | Phase 7 |

Not decided by me and not assumed: prices, tiers, usage limits, legal or tax positions, payment-provider choice.

## Waiting on you, in the order they unblock work (updated 2026-12-17)

Each row is a decision only you can make. "Default" is what I have built or will build if you say nothing; I will never set prices, limits, legal or tax positions.

| Unblocks | Decision | My recommendation | Without an answer |
|---|---|---|---|
| 2C blind count and variance approval | **OD-07** the variance amount that needs a manager, and **OD-09** who approves | A per-tenant amount you choose; manager approves; the counter cannot approve their own | Not built. No number is assumed. |
| Promotions, price lists, quantity breaks | **OD-02** VAT-inclusive prices | Per tenant, inclusive for retail | Not built. Sales keep adding VAT on top. |
| Gift cards and loyalty | **OD-11** | Small POS-owned engine with liability reporting | Not built. The exchange uses a VOUCHER label only as a non-cash tender. |
| Account sales and credit | **OD-10** | Invoice and credit check through Invoicing and CRM | Account sales stay as they are; exchanges refuse them. |
| Posting each tender and exchanges to the ledger | **OD-05** | Per shift; cost of sales after the stock switch | Session totals only; exchanges unchecked, so the setting is off. |
| Numbered tax-invoice receipts | **OD-13** (needs tax advice) | Slip plus invoice on request | Till slips only. |
| Card terminals | **OD-06** | Start with externally recorded card payments | None built. |
| Hardware | **OD-14** | Browser printing, keyboard-wedge scanners first | None built. |
| Offline selling | **OD-15** and the outbox question | Cash-only offline first | Not built. |
| Historic non-cash sales that never reached the ledger | **OD-16** | Report first; catch-up only with accountant approval | Nothing posted. |
| Fuel shop link, AI | **OD-12**, **OD-17** | As listed above | Not built; AI stays paused. |
| Treated as agreed unless you object | S-2 (catalogue types PRODUCT and CONSUMABLE, and items with no type, count as stock), Tills P-1..P-5, Payments P-1..P-5, Posting-status P-1..P-4, Phase 2 P2-1..P2-4, Exchanges X-1..X-5, Purchase suggestions PS-1..PS-3, Customer link CL-1..CL-4 | As written in each design document | Built on these defaults. |

