# Shared payment-event intake

Owner decision (23 Dec 2026, "Events payment webhook"): a reusable, provider-independent payment integration, not an Events-only callback.
Built in parts. **Part 1 (patch 1013, migration V1504) is the store and the checks. Part 2 (patch 1014, migration V1505) is managing endpoints and the queue. Part 3 (patch 1015) is the screen. Patch 1024 (migration V1512) lets one person with a new right apply a matched "mark paid" notification, off by default and refused until a provider check exists. Patch 1021 (migration V1510) clears old stored body text, off until you switch it on. Patch 1020 (migration V1509) shows a person what a matched notification would mean, without applying it. Patch 1018 (migration V1507) matches stored events to the module that owns the payment, recording an owner and nothing more. Patch 1017 adds the public receiving address, switched off. Patch 1016 (migration V1506) makes a new endpoint, and a new signing secret, wait for a second person. Nothing public calls the intake yet, and nothing is matched, paid, refunded or posted.**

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
- `POST /endpoints/{id}/rotate-secret`: asks for a new secret, shown once (from 1016 it works only after a second person approves it; before that it replaced the old one at once).
- `POST /endpoints/{id}/revoke`: stops the endpoint for good; its token then gets the same answer as an unknown one.
- `GET /events?handling=&limit=`: newest first, up to 200, no bodies. With no state it lists what needs a person (UNMATCHED, FAILED, CONTRADICTORY). `GET /events/{id}` adds the redacted body and the hash of a contradicting body.
- `POST /events/{id}/resolve` with `DONE` (handled by hand) or `IGNORED` and a note of 10 to 500 characters (no 13-digit numbers). An event closes once; the event itself is never changed. It pays and posts nothing.
Every change is audited (PAYMENT_ENDPOINT_CREATED, PAYMENT_ENDPOINT_SECRET_ROTATED, PAYMENT_ENDPOINT_REVOKED, PAYMENT_EVENT_CLOSED) without the token or secret. No screen yet.

## The screen (patch 1015, web only)
Settings, Company tab, "Payment notifications", for people holding `PAYMENT_EVENTS_MANAGE`. It starts with a plain note that no provider can send yet. Endpoints: a list (provider, name, token prefix, scheme, headers, event ID field, last received, refused calls), "Add an endpoint" (provider code, name, how it signs, headers, JSON fields; checked before sending), "Replace secret" and "Revoke", each after a warning. The token and secret appear once, in a window, and are dropped when it is closed. Events received: a view chooser (needs a person, received, handled by hand, ignored), "Open" shows the redacted body and, for an open event, a form to close it as handled by hand or ignored with a note.

## Second-person approval (patch 1016, migration V1506)
Owner decision 0800 asks for stronger controls on payments, so creating an endpoint and replacing a signing secret now need a second person.
- **New right** `PAYMENT_EVENTS_APPROVE` (sensitive, marked as needing a second person, company ADMIN roles). Existing admins get it at their next sign-in.
- **A new endpoint** is made as PENDING_APPROVAL. Its token and secret are shown once as before, but the intake refuses it until someone else approves. The person who made it cannot (checked in the code and by a database constraint).
- **A new secret** is kept encrypted as a waiting secret; the old secret keeps working until a second person approves, then the new one replaces it. Only one request can wait at a time. Asking is only possible on an active endpoint.
- `POST /endpoints/{id}/approve` does either, depending on what waits. It answers 403 if the approver is the person who asked.
- **Revoking stays immediate** for one person, and also clears any waiting secret. A pending endpoint can be revoked.
- Endpoints that were active before this patch stay active. A pending endpoint counts toward the limit of 20.
- Audit: PAYMENT_ENDPOINT_SECRET_REQUESTED, PAYMENT_ENDPOINT_APPROVED, PAYMENT_ENDPOINT_SECRET_APPROVED. (The 1014 action PAYMENT_ENDPOINT_SECRET_ROTATED is no longer written.)
- The screen shows "Waiting for a second person", an Approve button for people holding the approve right, and "New secret" instead of "Replace secret".
A company with only one administrator cannot approve its own endpoints until a second person holds the approve right.

## The public receiving address (patch 1017, no migration)
`POST /api/v1/public/payment-events/{token}` is where a payment provider sends its notifications. It needs no login; the token picks the endpoint and the signature proves the sender.
- **Off by default.** The setting `handyflow.payment-events.public-enabled` (environment variable `PAYMENT_EVENTS_PUBLIC_ENABLED`) is false until you turn it on. While it is false, every call is answered 404 before anything is read or stored.
- **Answers carry no body and give no reasons:** 404 unknown address or switched off; 401 not genuine; 400 genuine but unreadable; 413 too large (over 262,144 characters); 200 stored, or already seen. A repeat, and a copy that contradicts an earlier one, are also 200 so the provider stops retrying; the queue shows the conflict.
- **Rate limit:** 600 calls per client address per 10 minutes, set in `RateLimitFilter` like the other public receivers. The number is a first guess for you to tune.
- The body is read as raw bytes and decoded as UTF-8 once, because the signature covers the exact bytes. Do not put a proxy or filter in front that rewrites the body.
- It only stores and checks. Nothing is matched, paid, refunded or posted. JSON bodies only.
- Before turning it on: give each provider its address (the screen shows the path once, next to the token; put your server's name in front), have a second person approve the endpoint (1016), and clearing of old stored bodies is built but off (see the section on clearing).
- `PublicPathsPinnedTest` now lists the path, so dropping it from `SecurityConfig` or `RateLimitFilter` fails the build.

## Matching (patch 1018, migration V1507)
A stored event starts as RECEIVED. Matching asks each module that owns payments "is this payment reference yours?" and records the answer. **It never pays, refunds, changes a booking or posts anything.** Events owns booking and ticket status, and the shared payment capability owns allocation; the intake does not look inside them.
- **The hook:** a module that owns payments implements `PaymentEventMatcher` (`module()` code such as EVENTS, and `owns(tenant, provider, reference)`), registered as a Spring bean. Since patch 1019 **Events implements it** (`EventsPaymentEventMatcher`, module code EVENTS); no other module does yet.
- **The rules:** no reference, or no module claims it: UNMATCHED (with a plain reason). Exactly one module claims it: MATCHED, with that module and the time. Two or more claim it: UNMATCHED, never a guess.
- **A failing matcher** never gives a partial answer: the event stays RECEIVED and is tried again; after 5 tries it becomes FAILED for a person.
- **Only an event still RECEIVED is changed**, so a person's decision, or a contradiction found in the meantime, is never overwritten. The event's body, hash, ID and reference stay unchangeable.
- **When it runs:** by the "Run matching" button (`POST /api/v1/platform/payment-events/events/match`, needs PAYMENT_EVENTS_MANAGE, audited as PAYMENT_EVENTS_MATCH_RUN, up to 200 events of that company), and by a background sweep once a minute that is OFF by default (`handyflow.payment-events.match-enabled`, environment variable `PAYMENT_EVENTS_MATCH_ENABLED`).
- **The screen:** a "Matched" view, a "Run matching" button, and each event says "matched to EVENTS" or why it was not matched.
- A matched event can still be closed by a person as handled by hand or ignored.

## Events recognises its payments (patch 1019, migration V1508)
Events says a payment notification is its own when the same company has an event payment, or a refund of one, whose stored provider reference equals the notification's payment reference and whose provider name is the same (capitals ignored). It only reads. It changes no payment, refund or booking.
- `events` may now depend on `paymentevents` (module rules); `paymentevents` still depends only on `shared`.
- V1508 adds two lookup indexes (no data change).
- **What decides whether it matches:** the endpoint's payment-reference path must point at the field the provider echoes back as the reference Events stored in `provider_ref`. If it points elsewhere, events show as "Not matched". Check one real test notification per provider before relying on it.
- The endpoint's provider code must equal the provider name on the event payments (for example PAYFAST), capitals ignored.
- Matched events are only labelled. Marking a ticket paid, handling a refund or a reversal, and posting to the books are still not built and need your approval.

## What a matched notification would mean (patch 1020, migration V1509)
Your choice: **prepare only.** For a MATCHED event, the event screen shows a proposed outcome in words. **Nothing is applied to any payment, ticket or refund**; the line says so. HandyFlow also has no confirmation call to the provider yet, and a signature alone only proves who sent the notification.
- **Fields (per endpoint, `PUT /endpoints/{id}/mapping`, right PAYMENT_EVENTS_MANAGE, audited as PAYMENT_ENDPOINT_MAPPING_CHANGED with no detail):** where to find the payment status and the amount in that provider's notifications, whether the amount is in cents, and the status words that mean paid, failed or refund (capitals ignored, up to 10 words of 40 characters per list, no word in two lists). A status field needs at least one paid word. Revoked endpoints cannot be changed. No second person is needed because it feeds only a proposal.
- **The proposal** is worked out when an event is opened, from the stored (redacted) body and a read-only answer from the owning module (for Events: the newest event payment with that provider reference, its state and the amount asked for). It is never stored.
  - Paid word, payment still pending, amount equal: "would be marked paid".
  - Paid word, amount different, or payment already expired or cancelled: "REVIEW": the ticket would not be issued and a refund decision would be flagged.
  - Payment already paid, or already waiting for a refund decision: "nothing would change" (a repeat).
  - Failed word: "would be marked failed" only for a pending payment, otherwise "nothing would change".
  - **Refund or reversal words: always "a person deals with it"; never automatic.** (Your choice.)
  - Status not in any list, amount unreadable (only plain positive numbers are read), or payment not found: "nothing to propose".
- This copy of the rules is only wording for a person to read. When applying is built, Events' own decision table (`PaymentDecider`) decides, not this text.
- **To do for each provider, before it is useful:** set the fields from one real test notification, and check the status words.

## Clearing old stored bodies (patch 1021, migration V1510)
Your decisions (26 Dec 2026): clear the stored body text **365 days** after an event was closed, and **only closed events** (handled by hand or ignored).
- **Only the body text goes.** The event record, its fingerprint (hash), event ID, reference and handling history are kept for good. Events are still never deleted.
- **Which events:** DONE or IGNORED events whose closing time is more than 365 days ago. Open, failed, contradictory, unmatched and matched events keep their body until a person closes them (then the 365 days start).
- **Off by default.** Clearing cannot be undone, so nothing is cleared until you set `PAYMENT_EVENTS_RETENTION_ENABLED=true` (property `handyflow.payment-events.retention-enabled`). The number of days is `PAYMENT_EVENTS_RETENTION_DAYS` (property `retention-days`), 365 unless changed; fewer than 30 or more than 3,650 is refused and nothing is cleared.
- **When:** a daily pass at 03:30 South African time, up to 500 events per pass, oldest first. It logs a count only.
- **The database guard** allows exactly one change to a body: from the text to nothing, on a closed event, with the time recorded. A body can never be edited, put back, or cleared on an open event, even by hand.
- **The screen** tells a person the body was cleared and when. A cleared event has no proposed outcome.
- **No audit row is written for the daily pass** (it is not a person's action). The cleared time is on each event.
- Before switching it on: make sure anything you need from the body (for audits or disputes) is kept elsewhere; after clearing, only the hash proves what was received.

## Applying a matched notification (patch 1024, migration V1512)
Owner decisions, 26 Dec 2026: one person with a new right confirms; the first version only marks a waiting ticket payment as paid; refunds and reversals are never applied by HandyFlow; the provider check is a hook with no provider behind it yet.
- `POST /events/{id}/apply`, right `PAYMENT_EVENTS_APPLY` (V1512 gives it to the ADMIN role, as it did for the approve right). The event must be MATCHED and the proposal shown on the event must be "mark paid" (waiting payment, exact amount). Anything else, including every refund, reversal, failure or unclear case, is refused.
- **Off by default.** Nothing is applied until `PAYMENT_EVENTS_APPLY_ENABLED=true` AND a provider check exists for the endpoint's provider. No provider check exists yet (`PaymentEventVerifier` has no implementation), so every apply is refused with "There is no provider check for ... yet, so nothing was applied." Turning the switch on today therefore still applies nothing.
- Order: read and check without a lock; ask the provider (outside any database transaction) whether it received exactly this amount; then lock the event, check everything again, hand the payment to Events, and close the event as DONE with who applied it, when, and what Events answered. If the provider cannot be asked or does not confirm, nothing changes and the event stays open.
- Events applies it through its own payment ledger, with its own decision table, once (the stored event's id is the key). Events can still decide not to issue the ticket: a late payment, or one for a finished event, is flagged for a refund decision, and that outcome is recorded (`REQUIRES_REFUND`). A payment Events cannot find, that is already settled, or that belongs to another provider changes nothing and leaves the event open.
- Applied events cannot be changed afterwards (who, when and the outcome are fixed by the database). The stored body, hash and reference are untouched. Audit `PAYMENT_EVENT_APPLIED` records the module and outcome only: no reference, amount or body.
- Not built: a real provider check (needs the provider named and its documentation), applying a failed payment, any refund or reversal handling, applying by a second person.

## The queue
`payment_events.handling` is RECEIVED, UNMATCHED, FAILED, CONTRADICTORY, DONE or IGNORED. Closing as DONE or IGNORED needs a time and a note. The intake writes only RECEIVED and CONTRADICTORY; a person closes events as DONE or IGNORED (part 2); UNMATCHED and FAILED are for the later matching part.

## Not built (parts 2 and later)
- Matching an event to a company, event, booking and payment; moving it to UNMATCHED, FAILED or DONE; handling delayed and out-of-order events; refunds and reversals as separate events; server-side confirmation with the provider; the hand-over to Accounting.
- Form-encoded notifications (PayFast sends these). Part 1 reads JSON only; a genuine call that is not JSON is counted as refused.
- A retention period for stored bodies (owner to set days).
- Fields that hold amounts or currency are not read yet.
- Two secrets working at the same time during a change (the old one works until the new one is approved, then it stops).

## Checks run (1013)
`PaymentEventRulesTest` 9 tests pass (HMAC pinned to RFC 4231 test case 2, time window edges, redaction, names and IDs, migration and service wiring). 25 of 25 breakages caught (3 first missed, tests added). V1504 run twice on scratch Postgres: edits to the body, hash and event ID refused, delete refused, duplicate event ID refused, a bad provider code or a timestamped scheme without a header refused, handling changes allowed. The service's SQL statements were run by hand. Not run: Maven, Spring, Mockito, the service against a real database from Java, a real provider.

## Checks run (1014)
`PaymentEventAdminTest` 7 tests (and the 9 from 1013) pass; 32 of 32 breakages caught (5 first missed, assertions added). V1505 run twice on scratch Postgres with two companies: only the company with an ADMIN role got the right and its token version rose once, none on the second run. Not run: Maven, Spring, the service and controller against a real database, a real request.

## Checks run (1015)
Web: `paymentEvents.logic.test.ts` and `PaymentEventsSection.test.tsx` 24 tests; 31 of 31 breakages caught (6 first missed, tests added); the full `src/pages/settings` suite 17 files, 126 tests pass. Not run: a real browser.

## Checks run (1016)
Server: `PaymentEventAdminTest` 12 tests (19 across the payment-event tests) pass; 26 of 26 breakages caught (1 first missed). V1506 run on scratch Postgres on top of V1504 and V1505 with an active endpoint already there: it exposed two mistakes in my first draft (the status column was too narrow for PENDING_APPROVAL, and an old check refused any status other than ACTIVE or REVOKED), both fixed; then run twice cleanly, the old endpoint stays active, a creator approving their own request is refused, a waiting secret without an asker is refused, and only the company with an ADMIN role got the new right. Web: 15 screen tests and the logic tests pass, 15 of 15 breakages caught (1 first missed), full Settings suites 17 files, 128 tests. Not run: Maven, Spring, the service against a real database from Java, a real browser.

## Checks run (1017)
Server: the payment-event tests (19 across the two classes) pass; 16 of 16 breakages caught (1 first missed: a login check added to the receiver, caught after the test was widened); the public-path rules in `PublicPathsPinnedTest` were checked by hand against the new files (the build runs the real test). Web: 26 tests in the two payment-event files pass, 7 of 7 breakages caught (1 first missed), Settings suites 17 files, 130 tests. Not run: Maven, Spring, a real request through the security chain, a real provider, a real browser. Nothing sends to it until you switch it on.

## Checks run (1018)
Server: the payment-event tests (24 across the two classes) pass; 30 of 30 breakages caught (4 first missed, tests tightened). V1507 run on scratch Postgres on top of V1504 to V1506 with an event already stored, twice: a matched event without a module refused, a lower-case module code refused, an unknown state refused, a negative attempt count refused, the event's reference and body still unchangeable and undeletable. The matching service itself was not run against a database from Java (no Spring or Mockito here); its SQL and rules are checked by tests of its source and of the rules. Web: 32 tests in the two payment-event files pass, 13 of 13 breakages caught. Not run: Maven, Spring, a real matcher, a real browser.

## Checks run (1019)
Server: the payment-event tests (25 across the two classes) pass; 14 of 14 breakages caught. V1508 run twice on scratch Postgres on stub payment and refund tables; the exact lookup was run by hand: own payment with the provider in another case true, own refund true, another company's payment false, wrong provider false, unknown reference false. Web: payment-event tests pass. Not run: Maven (including the module-rules test with the new dependency), Spring, the matcher against a real database from Java, a real provider notification.

## Checks run (1020)
Server: the payment-event tests (32 across the two classes) pass; 27 of 27 breakages caught. V1509 run twice on scratch Postgres with an active endpoint already there (old row kept; new columns empty and cents off), and Events' read-only lookup run by hand (own company finds the state and amount, another company finds nothing). Web: 40 tests in the two payment-event files pass, 16 of 16 breakages caught (1 first missed). Not run: Maven, Spring, the proposal against a real database from Java, a real provider notification, a real browser.

## Checks run (1021)
Server: the payment-event tests (35 across the two classes) pass; 27 of 27 breakages caught (1 first missed). V1510 run twice on scratch Postgres with events already stored. By hand: an open event's body cannot be cleared, a body cannot be edited, cleared without a time, cleared while changing its state, put back, or have its cleared time changed, and a cleared event cannot be deleted; the service's exact statement cleared only the one event closed 400 days ago (not the one closed 100 days ago, not the open one), and a second run cleared none; handling and the hash were kept. Web: 42 tests in the two payment-event files pass, 5 of 5 breakages caught. Not run: Maven, Spring, the clearing service from Java against a database, the daily schedule, a real browser.

## Checks run (1024)
Server: the payment-event tests (42 across the three classes) pass; 42 of 42 breakages caught (10 first missed, tests tightened). V1512 run twice on scratch Postgres with events already stored. By hand: applied columns set half-way refused, applying an event that is not closed refused, applying and closing together accepted, then changing the outcome, who applied it, or clearing the time refused, delete refused, body edits still refused, and clearing the body of a closed event still allowed. Web: 50 screen and logic tests, 19 of 19 breakages caught (4 first missed, tests tightened). **Not run:** Maven, Spring, Mockito or Hibernate tests, the Modulith rules test with the new use of the Events ledger from the matcher, a request through the real security chain, Events' ledger against a real database from Java, a real browser, any provider.

