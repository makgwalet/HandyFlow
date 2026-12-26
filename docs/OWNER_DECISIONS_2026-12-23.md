# Owner decisions recorded 23 Dec 2026

Source: the owner's reply of 23 Dec 2026 10:56. These authorise design and implementation baselines. They do not mean the current code already complies. Nothing here is a legal, tax or standards claim.

## Decided

**HandyFarm**
- Offline: full capture with server-side validation on sync. Every offline record gets a device-generated unique ID and an idempotent sync identity. States PENDING_SYNC, SYNCED, REJECTED, CONFLICT are visible. Server changes are never silently overwritten; conflicts follow explicit rules and a supervisor review queue. Final financial postings, permission changes and controlled approvals are server-confirmed only. Keep who captured it, the device, local time, server receipt time and validation outcome.
- Sire or dam from another farm: allowed as an external breeding reference (external animal reference, farm of origin, owner/breeder, registration number, breed, pedigree, documents). Linked to a HandyFarm animal only when the source farm explicitly shares that breeding information. Internal record and external reference stay clearly distinct. No access to the other farm's records.
- Access scopes down to production units: Tenant → Farm → Production Unit → Enterprise/Area → Resource. Farm access does not mean every unit. Managers get wider access by explicit permission. Cross-farm access is granted separately and audited.

**POS** (baseline, see the owner's list): Supply Chain is the stock authority once switched; prices VAT-inclusive by default; count variances of R500 or more per line (at valuation cost) need manager approval and a counter cannot approve their own; account sales via CRM and Invoicing; one journal posting per shift with tenders identifiable; gift cards and loyalty POS-owned; till slips for sales and formal tax invoices through invoicing; browser printing and keyboard-wedge scanners; card payments recorded externally; offline cash-only; missing ledger postings reported and reconciled before catch-up; Payment capability owns combined fuel-and-shop allocation; AI paused. Preserve the original sale and full history for exchanges, returns, refunds and adjustments.

**Timestamps (platform-wide)**: store UTC instants; expose ISO 8601 with Z; store each tenant's IANA timezone; render in the tenant zone unless a user preference overrides; never rewrite history when a tenant changes zone; date-only business values use a date type; offline events keep device-local time with offset plus server-received time. Do not hard-code +02:00. First step is an audit of created_at columns, DTOs, scheduled jobs, reports and frontend formatting before any change.

**Tasks**: explicit Task–Employee link, but employee is not the only assignee type (employee, team/department where supported, external collaborator via controlled identity/contact, unassigned). Creator, owner, assignee and approver are separate. Assignment is tenant-scoped and checked for active status and access. When an employee leaves, keep history and reassign or close open work. Plan limits count active users assigned to Tasks, with enforcement OFF, MONITOR or ENFORCE; numbers come from the commercial catalogue; no per-task charges in the first release.

**Leads nav**: order Leads, Clients, Contacts, Opportunities/Deals, Activities, Reports (Leads must stay a distinct workflow). Conversion is an explicit workflow with duplicate detection, keeps the lead's history, and never creates a second client.

**0908 Sign-in pause**: cannot be switched off. Tenants may set thresholds and pause length within platform minimums (never zero, no bypass). Audited administrator recovery and secure self-service recovery.

**0910 Completed leave**: line managers see completed leave in their reporting line (dates, type, duration, outcome where needed). Not exposed: medical certificates or attachments, sensitive reasons, bank, payroll or unrelated personal data, anyone outside their line. HR keeps broader access. Changes and access to sensitive documents are audited.

**0800 API keys**: first-class integration credential, never a user password or login. Cryptographically random; secret shown once; only a strong one-way hash stored, with a non-secret prefix/key ID; scoped to tenant, integration, environment and explicit permissions; expiry, rotation, revocation, last used, owner; admin creates or rotates, high-risk scopes need a separate approval; no default wildcards; rate limits, monitoring and alerts; secrets redacted from logs, audit, errors and support tools; last-used and access history without the secret; tenant isolation and normal permission checks on every request. Payments, payroll, financial posting, user administration and security settings need stronger controls. Prefer short-lived OAuth client-credentials where supported.

**Events payment webhook**: build it as a reusable, provider-independent payment integration, not an Events-only callback. Verify signatures; store the raw or safely redacted event before processing; idempotent on provider event ID and payment reference; handle duplicate, delayed and out-of-order events; match tenant, event, booking and payment; update state only after server-side verification; refunds and reversals are distinct events; reconciliation queue for unmatched, failed or contradictory events; never trust the browser return URL. Events owns ticket/booking status; the shared payment capability owns execution and allocation; Accounting gets the posting through its controlled integration.

## Done so far
- 0955: sign-in pause always on, inside platform limits (3 to 10 wrong passwords, 5 to 1440 minutes; platform numbers 5 and 15 are my proposal).
- 0956: Leads nav. You chose the order Leads, Clients, Contacts, Opportunities/Deals, Activities, Reports. Only Insurance Brokerage has a Leads screen, so only its sidebar changed (Leads, Clients, Policies, ...). The Customers (CRM) module has no separate Leads workflow yet (leads are pipeline stages), so it was left alone. The CRM conversion now has duplicate detection (0968); the Leads screen followed in 0969.
- 0957: completed leave for line managers (0910). Managers already saw finished leave; the employee's private reasons and certificate flags are now hidden from non-HR viewers.
- 0958: timestamp audit written (`docs/TIMESTAMP_AUDIT_2026-12-23.md`), read-only. No timestamp behaviour changed.
- 0959: Tasks employee link (optional employee reference on a task) and the Tasks plan limit (OFF/MONITOR/ENFORCE, number set by a platform administrator). Team, external collaborator and approver assignment are still to build.
- 0960: platform API keys, part 1 (store, create, approve, rotate, revoke, history). Keys cannot authenticate requests yet; see `docs/platform/PLATFORM_API_KEYS.md`.
- 0961: Tasks screens for the employee link, the plan-limit banner and a list of open tasks linked to people who have left (see `docs/tasks/TASKS_CHANGELOG.md`).
- 0962: warehouse manual allocation screen ("Choose stock" on an order line while picking), using the 0953 endpoints.
- 0963: warehouse activity billing screens (switch, price list, manual charge, charge list, charges behind an invoice), using the 0950 to 0952 endpoints.
- 0964: activity charges listed on the invoice PDF under the handling fee.
- 0965: pallets received (a count on the inbound shipment and a new priced event, off unless the client's activity billing is on and a pallet price is set).
- 0966: four more warehouse rights (locations, floor map, replenishment, alerts); nobody loses access. EXPORT not built: there is no warehouse export to guard.
- 0967: the receive form can take the pallet count while receiving (screen only; same rules as 0965).
- 0968: Customers (CRM) convert: a won lead that looks like an existing customer (same VAT number, phone or name) needs a written reason to convert; otherwise unchanged. 
- 0969: a Leads screen first under Customers in the CRM sidebar (the same list fixed to leads; screen only). The Customers screen still shows both.
- 0970: Tasks department (the HR department a task is for) and optional approver. A task with an approver can only be finished by that person or a Tasks administrator; no task has one at upgrade.
- 0971: the Tasks screens for department and approver (panel on the task, ask-for-sign-off button, a "waiting for your sign-off" list on Tasks home).
- 0972: warehouse transfer orders in transit (migration V1490): stock moves between two warehouses, in transit in between; good unallocated stock only, lots kept, no serial items; a shortfall goes back to a source location; nothing written off automatically; server only, no screens yet.
- 0973: the Transfers screen in Warehousing: list, new transfer, dispatch, cancel draft, receive and send back, and an "on its way now" panel (web only).
- 0974: warehouse kitting (migration V1491): a recipe per kit item, builds that take exactly the recipe's components from good unallocated stock in one warehouse and add the kits; builds never edited; server only, no screens yet.
- 0975: the Kitting screen in Warehousing: recipes, build kits (picks must match the recipe exactly), build history (web only).
- 0976: warehouse un-kit step (migration V1492): part or all of one finished build is taken apart, components return in their own lots in proportion, MANAGE or ADMIN only; server only, no screens yet.
- 0977: the take-apart screen on the Kitting page (MANAGE and ADMIN only; web only).
- 0978: warehouse labels as ZPL text (location, item, pallet licence plate, shipping); downloaded, not sent to a printer; plates not yet linked to stock.
- 0979: the Labels page (locations, items, pallet plates); web only.
- 0980: a ZPL shipping label button on closed packages; web only.
- 0981: pick waves on the server (one client per wave; release starts each order with today's rules; picks stay per order).
- 0982: the Pick waves page (MANAGE and ADMIN to change; web only).
- 0983: add pending orders to a draft wave; web only.
- 0984: cold-chain on the server (optional limits per location, typed readings, excursions to acknowledge; nothing blocked automatically).
- 1023: Servers run in South African time (owner answer, 26 Dec 2026). Report only: plain TIMESTAMP columns hold South African wall-clock; do not set the JVM/JDBC zone to UTC before converting them. See docs/TIMESTAMP_FOLLOWUP_2026-12-26.md.
- 1022: Every patient credit note now waits for a second person. Asking writes a request only; a different person with the new right `CLINIC_CREDIT_NOTE_APPROVE` (Practice Manager and Clinic Administrator) approves, and only then is the numbered credit note issued. The person who asked can never approve or turn down their own request, and can take it back. Credit notes already issued are untouched. The reason stays internal. Existing screens and the `POST /billing/credit-notes` answer change: it now returns a request, not a credit note.
- 1021: Stored bodies of payment notifications are cleared 365 days after the event was closed, only for closed events (handled by hand or ignored). Only the body text goes; the event, hash, reference and history stay. OFF until you set PAYMENT_EVENTS_RETENTION_ENABLED=true, because it cannot be undone. Migration V1510.
- 1020: A matched payment notification shows a proposed outcome to a person (would be marked paid, amount differs, repeat, late, failed), labelled "proposed only". Nothing is applied. Refunds and reversals are always left to a person. Needs per-provider field settings (status and amount fields, status words). Migration V1509. Still open: applying after a person confirms (needs a provider confirmation call and your approval rule).
- 1019: Events now recognises its own payment notifications by provider reference (event payments and their refunds, same company and provider), read only. Matched events are labelled only: no ticket is marked paid, no refund handled, nothing posted. Module rules: `events` may depend on `paymentevents`. Migration V1508 (two indexes). Next, when you approve it: what a matched payment notification should be allowed to do.
- 1018: Payment events can be matched to the module that owns the payment, through a small hook (`PaymentEventMatcher`). Matching only records the owner; it never pays, refunds, changes a booking or posts anything. No module implements the hook yet, so nothing matches today. The background sweep is OFF by default (`PAYMENT_EVENTS_MATCH_ENABLED`); the Run matching button works. Migration V1507. Next, when you approve it: the Events side that recognises its own payment references.
- 1017: Payment notifications can now be received at `/api/v1/public/payment-events/{token}`, but the receiver is OFF by default (`handyflow.payment-events.public-enabled`, environment variable `PAYMENT_EVENTS_PUBLIC_ENABLED`). Rate limit 600 per client per 10 minutes is a first guess. It stores and checks only. Still open:  provider choice, form-encoded notifications.
- 1016: Payment event endpoints need a second person. A new endpoint, and a new signing secret, work only after a different person with the new right PAYMENT_EVENTS_APPROVE approves them (the person who asked cannot). The old secret keeps working until the new one is approved. Revoking stays immediate for one person. Endpoints already active stay active. Migration V1506; the screen has an Approve button. A company needs two people holding the approve right to use this.
- 1015: Payment notifications screen in Settings (Company tab) for people with PAYMENT_EVENTS_MANAGE: endpoints (add, replace secret, revoke; token and secret shown once) and the events queue (read, close as handled by hand or ignored, with a note). It says on the screen that no provider can send yet. Web only.
- 1014: Payment event intake, part 2 (migration V1505): a company administrator can create endpoints (token and signing secret shown once), replace a secret, revoke, read the queue of events and close one as handled by hand or ignored, with a note. New right PAYMENT_EVENTS_MANAGE for company ADMIN roles. Server only, no screen, still nothing public and nothing paid or posted. I used one right and no second approver; tell me if creating or rotating should need a second person.
- 1013: Shared payment-event intake, part 1 (migration V1504): a provider-independent store for payment notifications. Each company gets its own callback token and signing secret (secret encrypted, shown once later); a call is kept only if its signature (and time, where sent) is proved; the body is stored redacted before anything acts on it; a repeated event ID is a retry, a changed body marks it for a person. Nothing is public yet and nothing is matched, paid or posted. You chose: store, verify and queue with no public path; a per-company token plus secret; keep the redacted body and set the days later. Details: docs/platform/PAYMENT_EVENT_INTAKE.md.
- 1012: Warehousing: moving a pallet licence plate can now move its stock. A separate "Move plate" action sends the plate and every stock line on it to a new location as transfers in the stock record; if any line is short or the location cannot take it, nothing moves. Needs PICK_PACK, MANAGE or ADMIN. Recording stock on a plate still moves nothing. No warehouse switch.
- 1011: API keys: the Make a key window picks permissions from a list of the ones the person holds (server endpoint `/permissions`), sensitive ones marked.
- 1010: API keys screen (Settings, Company tab).
- 1009: Clinic credit notes: screen and PDF. The reason given is internal and is not printed on the PDF (I chose this; say if the practice should be able to print it). No tax wording.
- 1008: Clinic patient credit notes, server (25 Dec 2026). A credit note reduces what a patient owes on one visit (your choice). Numbered `PCN-` per practice; Clinic Administrator tier only. Not posted to the books; no second approver (you skipped that question: say if you want one, or a limit). PDF and screen next.
- 1007: Platform API keys part 2 (25 Dec 2026). Keys can authenticate, but the filter is OFF by default (`handyflow.api-keys.enabled`) and each integration can reach only routes you list (none by default). Header `Authorization: Bearer hfk_...`. Hard limits: user-only areas, payments/payroll/posting/ledger/bank, and writes outside the key's own routes. Access history and last-used built. Not built: rate limits and alerts, retention, a screen.
- 1006: Clinic: the Account screen says which refunds are taken off what was paid and which are record only.
- 1005: Clinic: money handed back counts against what was paid (decided 25 Dec 2026): account, outstanding list and statement balances go back up; taken from on-account money first, then the newest visit. Refunds made before 1005 are not counted. Account wording follows in 1006.
- 1004: Clinic: Reports screen in the Clinic menu for `CLINIC_REPORT_READ` holders, with CSV download.
- 1003: Clinic: practice reports (takings, claim outcomes, activity, debtors by scheme) as totals only, JSON and CSV; new right `CLINIC_REPORT_READ` for Practice Manager and Clinic Administrator only (V1500). Screen follows in 1004.
- 1002: Clinic: the patient statement PDF lists money handed back in its period, for information (totals unchanged; the reason is never printed).
- 1001: Clinic: a Hand back button on each patient payment (Clinic Administrator) and a "Handed back" list on the account; balances and statements are unchanged.
- 1000: Clinic: a Clinic Administrator can record money handed back to a patient against their payment (server only; no screen yet, balances unchanged, nothing is paid out from here).
- 0999: Warehouse labour: a supervisor can correct time for any active user, chosen from a name list, even with no timer that day.
- 0998: Clinic: filling in a letter template for a patient or visit is now access-logged (the known gap from 0996 is closed).
- 0997: Clinic: a failed write-off or scheme-payment posting now shows in Accounting's posting problems (a payment waiting for a bank does not).
- 0996: Clinic: reads of appointments, prescriptions and claims are now access-logged, and a new source test checks practice filtering, endpoint permissions and logging. Known gap: letter-template render with a patient id is not logged.
- 0995: Clinic: the AI switch screen (Practice setup > AI help, practice administrators) and the lab AI button hides while it is off.
- 0994: Clinic: AI help with lab results is OFF unless a practice administrator switches it on (closes CLN-03). The patient's name and file name are never sent. Existing practices start off. Switch screen is next.
- 0993: Warehouse labour screens: a Labour menu with My time (start/stop) and Team hours (report, stop, correct).
- 0992: Warehouse labour timers on the server: start/stop per task type, supervisor corrections with a reason, hours per day. No pay or targets. Screens are next.
- 0991: Tasks screen for it: a "Send back with comments" button and comment box for the approver on a task waiting for sign-off.
- 0990: Tasks sign-off notice to the approver, and "return with comments" by the approver (server; the request is cleared, the comment is added, the assignee is told; in-app only).
- 0989: cluster pick screens (By tote view on a released wave, with a CSV download).
- 0988: cluster pick list on the server (a released wave laid out by tote, one tote per order; picks still per order).
- 0987: plate contents screens (a Stock button on each issued plate: see, record and take off stock; a record only).
- 0985: cold-chain screens (Cold chain menu: readings list with open-excursion filter, type in a reading, acknowledge with a note, set and remove limits).
- 0986: plate contents on the server (what stock is on a pallet plate; a record only, nothing moves).

## Still open
- Warehouse: first marketplace and courier; mobile hardware target; whether Supply Chain inventory moves onto the warehouse engine long term; tier prices and when they bill; whether activity prices go through the second-person approval rule.
- HR: H2 payslip delivery default (safe default off); H5 price model.
- Insurance and Insurance Brokerage catalogue price and activation.
