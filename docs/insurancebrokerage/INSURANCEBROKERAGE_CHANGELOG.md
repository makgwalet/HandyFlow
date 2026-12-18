# Insurance Brokerage changelog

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
