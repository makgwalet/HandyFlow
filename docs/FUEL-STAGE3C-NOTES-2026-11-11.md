# Fuel Stage 3C: customer portal (2026-11-11)

Patches 0757 (backend, V654) and 0758 (web). Apply with `git am -3`.

## What it does
- Staff: Customers tab, **Portal access** button on each account (needs FUEL_MANAGE). Invite an email, see invite/active/revoked state, revoke.
- Customer: invite email -> `/fuel/portal/auth/accept-invite?token=...` -> sets name and password -> signed in. Later sign-in at `/fuel/portal/login`.
- Portal home: the customer's own account, orders, deliveries (receipts), and a **Request fuel** form (site, fuel type, litres, needed-by date, reference, notes).
- A request becomes a **QUOTE** order priced from the price list, with the note "Requested through the customer portal by <email>". Staff see it in Orders and confirm it as usual.

## Security model (same as the Warehousing portal)
- Portal JWT proves identity only. Every data call needs an ACTIVE grant for that account; otherwise the answer is 404 "Not found", so ids cannot be probed.
- Portal responses carry no cost, margin, tanks, drivers or internal notes. Draft invoice numbers are not shown.
- Register 5/hour and login 10/10 min via RateLimitFilter.
- Invite tokens: 7 days, single use. One live invite per account+email (V654 unique index).

## Limits (please read)
- Java is parse-checked here; your Maven build is the real compile. V654 was run on a scratch Postgres with stubbed parent tables, not your DB.
- `FuelPortalDataServiceTest` (8 tests) has not been run by me against Maven. Web: 109 fuel vitest tests pass (14 new).
- No notification to staff when a request arrives. They see QUOTE orders in Orders.
- No statements or invoices in the portal.
- No password reset or self-service re-invite (same as the other portals). Revoke and re-invite instead.
- Constants: max 10 open portal requests per account, 500,000 L per request.
- One portal user can hold grants to several accounts; the home page shows an account picker then.
- The invite link path must match the web route `/fuel/portal/auth/accept-invite`.

## Manual check
1. Customers -> Portal access -> invite your own email. Email arrives with the link.
2. Register, land on the portal, see only that account.
3. Request fuel: shows as Requested; in staff Orders it is a QUOTE with the portal note.
4. Call `/api/v1/fuel/portal/accounts/<another account id>/orders` with that token: 404.
5. Revoke access: portal shows "no longer active"; data calls 404.
6. Wrong password 11 times in 10 min: rate limited.
7. Second tenant: sees nothing of the first.
