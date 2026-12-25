# Shared payment-event intake

Owner decision (23 Dec 2026, "Events payment webhook"): a reusable, provider-independent payment integration, not an Events-only callback.
Built in parts. **Part 1 (patch 1013, migration V1504) is the store and the checks. Part 2 (patch 1014, migration V1505) is managing endpoints and the queue. Part 3 (patch 1015) is the screen. Nothing public calls the intake yet, and nothing is matched, paid, refunded or posted.**

## What part 1 does
- **Endpoints.** A company's callback address is an unguessable token (`hfpe_` + 32 characters); only its SHA-256 is kept. Each endpoint has its own signing secret, stored encrypted with the platform field-encryption key (`ENCRYPTION_KEY`, kept in the secrets store). Settings per endpoint: provider code (e.g. PAYFAST), scheme, signature header, timestamp header, and the JSON paths of the event ID, type and payment reference. Different providers need no code change for these.
- **Proving a call is genuine** (`PaymentEventRules.verify`): HMAC-SHA256 of the body (`HMAC_SHA256_BODY`) or of `timestamp.body` (`HMAC_SHA256_TIMESTAMPED`, accepted within 300 seconds either way; the time is covered by the signature). The signature may be written `sha256=<hex>`. The comparison takes the same time whatever matches. Bodies over 262,144 characters are refused. A call that fails any check is not kept; it only adds to the endpoint's `rejected_count` and `last_rejected_at`, so an outsider cannot fill the table.
- **Keeping it** before anything acts on it: the body is stored redacted. Secret-looking JSON fields (card, cvv, cvc, pin, password, secret, token, iban, account number, ID number, passport) are masked, and runs of 13 or more digits inside text are masked. A bare JSON number is left alone so a millisecond time stamp survives. The body's SHA-256 is kept too. The stored body, hash, event ID, provider, endpoint, company and time can never be changed (trigger), and rows are never deleted; only the handling columns change.
- **Repeats.** One row per company, provider and provider event ID. The same ID with the same body is a retry (DUPLICATE, nothing changes). The same ID with a different body marks the kept row CONTRADICTORY, counts it and keeps the new body's hash, for a person to look at.
- **The company comes from the endpoint**, never from the body.
- Never logged: the body, the secret, the token, the headers.

## Part 2: managing endpoints and the queue (patch 1014, migration V1505)
New right `PAYMENT_EVENTS_MANAGE` (sensitive, granted to company ADMIN roles only; existing admins get it at their next sign-in). Endpoints under `/api/v1/platform/payment-events`, all needing that right, none cached:
- `GET /endpoints`, `POST /endpoints`: list (never the token or secret) and create. Create returns the callback token and the signing secret **once**. Up to 20 active endpoints per company. Settings are checked: provider code, a name, the scheme, the signature header, the time header (needed for the timestamped scheme, refused otherwise, and different from the signature header) and the JSON paths.
- `POST /endpoints/{id}/rotate-secret`: a new secret, shown once, replacing the old one at once. The provider's calls are refused (and counted) until it is given the new secret. There is no overlap of two secrets yet.
- `POST /endpoints/{id}/revoke`: stops the endpoint for good; its token then gets the same answer as an unknown one.
- `GET /events?handling=&limit=`: newest first, up to 200, no bodies. With no state it lists what needs a person (UNMATCHED, FAILED, CONTRADICTORY). `GET /events/{id}` adds the redacted body and the hash of a contradicting body.
- `POST /events/{id}/resolve` with `DONE` (handled by hand) or `IGNORED` and a note of 10 to 500 characters (no 13-digit numbers). An event closes once; the event itself is never changed. It pays and posts nothing.
Every change is audited (PAYMENT_ENDPOINT_CREATED, PAYMENT_ENDPOINT_SECRET_ROTATED, PAYMENT_ENDPOINT_REVOKED, PAYMENT_EVENT_CLOSED) without the token or secret. No screen yet.
**Open question for the owner:** creating or rotating an endpoint needs only this one right and no second person. The decision on payments asks for stronger controls; say if creating or rotating should need a second approver like high-risk API keys.

## The screen (patch 1015, web only)
Settings, Company tab, "Payment notifications", for people holding `PAYMENT_EVENTS_MANAGE`. It starts with a plain note that no provider can send yet. Endpoints: a list (provider, name, token prefix, scheme, headers, event ID field, last received, refused calls), "Add an endpoint" (provider code, name, how it signs, headers, JSON fields; checked before sending), "Replace secret" and "Revoke", each after a warning. The token and secret appear once, in a window, and are dropped when it is closed. Events received: a view chooser (needs a person, received, handled by hand, ignored), "Open" shows the redacted body and, for an open event, a form to close it as handled by hand or ignored with a note.

## The queue
`payment_events.handling` is RECEIVED, UNMATCHED, FAILED, CONTRADICTORY, DONE or IGNORED. Closing as DONE or IGNORED needs a time and a note. The intake writes only RECEIVED and CONTRADICTORY; a person closes events as DONE or IGNORED (part 2); UNMATCHED and FAILED are for the later matching part.

## Not built (parts 2 and later)
- The public path itself, with its rate limit, in `SecurityConfig` and `RateLimitFilter`, and its place on the public-paths test list.
- Matching an event to a company, event, booking and payment; moving it to UNMATCHED, FAILED or DONE; handling delayed and out-of-order events; refunds and reversals as separate events; server-side confirmation with the provider; the hand-over to Accounting.
- Form-encoded notifications (PayFast sends these). Part 1 reads JSON only; a genuine call that is not JSON is counted as refused.
- A retention period for stored bodies (owner to set days).
- Fields that hold amounts or currency are not read yet.
- Provider key rotation overlap (two secrets at once).

## Checks run (1013)
`PaymentEventRulesTest` 9 tests pass (HMAC pinned to RFC 4231 test case 2, time window edges, redaction, names and IDs, migration and service wiring). 25 of 25 breakages caught (3 first missed, tests added). V1504 run twice on scratch Postgres: edits to the body, hash and event ID refused, delete refused, duplicate event ID refused, a bad provider code or a timestamped scheme without a header refused, handling changes allowed. The service's SQL statements were run by hand. Not run: Maven, Spring, Mockito, the service against a real database from Java, a real provider.

## Checks run (1014)
`PaymentEventAdminTest` 7 tests (and the 9 from 1013) pass; 32 of 32 breakages caught (5 first missed, assertions added). V1505 run twice on scratch Postgres with two companies: only the company with an ADMIN role got the right and its token version rose once, none on the second run. Not run: Maven, Spring, the service and controller against a real database, a real request.

## Checks run (1015)
Web: `paymentEvents.logic.test.ts` and `PaymentEventsSection.test.tsx` 24 tests; 31 of 31 breakages caught (6 first missed, tests added); the full `src/pages/settings` suite 17 files, 126 tests pass. Not run: a real browser.
