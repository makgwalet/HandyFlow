# Support sessions, administration and data rights (audit tab 9)

Migration V1537. Code: `admin` (sessions, prices, staff), `privacy` (export, closure, retention, breaches, AI), `shared` (the gate, the mask, the AI port).

## Looking into a customer's company

1. Staff open a session in the admin console: ticket, reason, parts of HandyFlow, 5 to 60 minutes (`POST /api/v1/admin/support-sessions`).
2. The console gives a link with a one-time code behind the `#`. It works once, for 60 seconds. The web app swaps it for a token (`POST /api/v1/auth/support-view`).
3. On **every request** `JwtAuthFilter` asks `SupportGate`, which reads the session from the database. No open session, no data. Nothing is cached, so an ended session is closed at the next click.
4. `SupportRules` decides on the address: only `GET`, only the chosen parts, and an address that nobody named is closed. Each address is counted in `support_session_views`, refused ones too.
5. `SupportView` holds the answer back and `SupportMask` takes out health, pay, identity and bank values by field name, and SA identity numbers in any text. Files are refused, because nothing in them can be hidden.
6. Every owner gets an email within about a minute, and the company sees all sessions at **Privacy and data** (`/settings/privacy`), old ones too. It can end an open session itself.

An owner can allow HEALTH, PAYROLL or IDENTITY for 1 hour to 7 days, and take it back at once.

**A new field or address.** An HR address is hidden unless `SupportRules.HR_WITHOUT_PAY` names it. In other modules a new sensitive field must have a name that `SupportMask` knows; add the word there when it does not.

**Emergency.** For a live incident. Someone else must agree within 60 minutes (service and database refuse the same person). Up to 60 minutes. The platform owner is told at once, the customer within minutes, and someone other than the person who used it reviews it within five working days. A reminder goes out daily when that is late.

The old `POST /api/v1/admin/auth/impersonate` answers 410.

## Two people

| Step | Who asks | Who agrees |
|---|---|---|
| Module price, tier price | `ADMIN_PRICING_MANAGE` | someone else with `ADMIN_PRICING_APPROVE` (platform owner) |
| Emergency access | `ADMIN_TENANT_IMPERSONATE` | someone else with `ADMIN_EMERGENCY_APPROVE` (owner, security) |
| Removal of old records | `ADMIN_RETENTION_MANAGE` | someone else with the same right |
| Closing a company | an owner | someone else with `PRIVACY_MANAGE`; the only owner may confirm alone when nobody else has the right, and this is marked |

There is no exception for a single platform owner. Add a second person first (admin console, Staff).

## Export

`privacy.TenantTables` reads the catalogue of the database each time, so a new table is in the export without a change. A table belongs to the company when it has `tenant_id`, or hangs by a foreign key on one that does. Everything else is listed in `contents.csv` with the reason. Left out on purpose: sign-in secrets, messages on their way, HandyFlow's own notes (the list `TECHNICAL`), and columns with passwords, codes and keys. Encrypted values are opened. One run at a time on its own thread, one snapshot of the database, seven days, three a day, download link of five minutes.

## Closing

Ask, confirm, 30 days (a CHECK in the database), stop at any moment, close. Closing sets `tenants.status = CANCELLED` and ends the sessions. **It deletes nothing.** Billing goes on as normal during the 30 days.

## Retention

Eight rules, all proposals, all in dry run. A rule removes only when an adviser's name is written down, it is switched on, one person asks and another agrees. The result of the run is the certificate. For a closed company a table is kept as a whole when it refuses deletion, when deleting would change a table that must stay, or when a record that stays holds the id of one of its rows, also without a foreign key (an invoice keeps its customer).

## AI

A module declares an `AiFeature` bean and asks through `AiGateway`; there is no other way out. Off until the company switches it on, read from the database on each question. `PersonScrubber` takes out names, identity numbers, phone numbers and emails. `ai_call_log` holds who, which record, model, when, and how much was taken out, never the words.

## Undo

Put the previous version of the application back, then run the rollback at the top of V1537. It drops the new tables with what is in them. Export files stay in the file store under `company-exports/`; remove them there.
