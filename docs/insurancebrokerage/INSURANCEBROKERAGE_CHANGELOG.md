# Insurance Brokerage changelog

## 0836 — VAT rate setting (V1373)

Your decision: VAT on commission is a per-company setting that is off (0) until set. The treatment itself is for the brokerage's own tax adviser to confirm; this patch makes no tax claim.

- New table `insbrok_settings` (one row per company; no row means 0).
- `GET /api/v1/insurance-brokerage/settings` (any brokerage role) and `PUT` (admin only).
- New commission invoices take their VAT from the setting (rate times the commission, to the cent). With the setting at 0, which is the default, invoices are exactly as before. Invoices already raised are not changed. When VAT is above 0 the ledger journal also credits VAT Output (account 2100), and if that account is missing the revenue is not posted and a warning is logged, as before.
- Web: an admin-only card on the Commission screen.
- Tests: 14 rule and 14 wiring tests (3 and 4 new), 5 web tests. Not run: Maven, a browser.

## 0835 — Safe fixes, round one (V1372)

No change to who is invoiced, how commission is worked out, or VAT.

- New `InsBrokRules` (pure): checks for cover type, premium frequency, negative money, commission 0 to 100, end after start, client type, payment against balance, and the renewal chain walk. The web screens already applied most of these; the server now does too (BRK-08).
- Quotes: the client and insurer must belong to this company and be switched on; changing a policy's insurer is checked the same way (BRK-07).
- Payments: the server refuses a payment above the balance or at zero, and each payment now leaves a row in `insbrok_commission_payments` (V1372) with who recorded it. New `GET /commission-invoices/{id}/payments`. Payments recorded before this patch show no rows; the invoice total stays correct (BRK-03, part).
- Renewal chain: now returns every term, oldest first, instead of only the policy and its direct renewal; guarded against loops (BRK-09).
- Web: a part-paid invoice now gets its colour, because the server says PARTIAL (BRK-15).
- Tests: 11 rule tests and 10 wiring tests; 3 web tests.
- Behaviour change to be aware of: existing policies or clients whose stored values break the new checks (for example a cover type outside the list) are refused on the next edit until corrected. Nothing is changed in stored data.
- Not run: Maven or Spring tests, a real browser.

## 0834 — Phase 0 audit (documentation only)

Added `BROKERAGE_STATUS.md`: what the module does today, 15 verified findings (BRK-01 to BRK-15), what from the plan is not built, and a proposed order of work.
No code, migration or behaviour changed. Nothing was run.
