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
