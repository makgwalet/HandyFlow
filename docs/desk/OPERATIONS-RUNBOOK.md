# Desk operations runbook

For whoever deploys, configures and supports HandyFlow. Written from the source on 2026-12-02; nothing here was exercised on a live environment, so verify each step on a copy first.

## 1. Moving parts

| Part | Detail |
|---|---|
| Application | Spring Boot 3.4 Modulith (`platform/`), one deployable. Desk is a module inside it |
| Database | PostgreSQL. Desk needs migrations V36, V145 and V1044 to V1056 (V1053 is the admin inbox's). Flyway applies them at start |
| Web app | React app (`handyflow-web/`); Desk staff pages at `/desk/...`, public pages at `/support/...` |
| Files | The platform file store (`documents` module) behind attachments; optional ClamAV daemon for scanning |
| Email | The platform `EmailService` sends all Desk email |
| Scheduler | One Desk job: the hourly SLA sweep |
| Rate limiting | `RateLimitFilter` with counters in the database |
| Optional | A mail provider that can POST incoming mail (email replies) |

## 2. Settings that matter

Set as environment variables or in `application-*.yaml`. Defaults are from the code.

| Setting | Default | Purpose and advice |
|---|---|---|
| `app.frontend.url` | `https://app.handyflow.co.za` (Desk services) | Base address in every link inside Desk emails (ticket, approvals, tracking). **Set it in every environment**; a staging system left at the default would email production links |
| `app.desk.attachments.scan-required` | `false` | `true` refuses any ticket file the scanner could not scan. Turn on only once a scanner is running |
| `documents.scan.provider` | `none` | `clamav` sends each file to a ClamAV daemon (clamd, INSTREAM). With `none`, files are recorded as "Not scanned" |
| `documents.scan.required` | (platform) | Platform-wide equivalent; refuses uploads when the scanner is unreachable |
| `handyflow.desk.inbound-email.secret` | empty | Shared secret the mail provider sends in `X-Desk-Inbound-Secret`. Empty keeps email-in **off** (the endpoint answers 404) |
| `handyflow.desk.inbound-email.domain` | empty | Mail domain for reply addresses (for example `support.example.co.za`). With the secret, switches reply addresses on in outgoing mail |
| `handyflow.desk.inbound-email.prefix` | `desk` | Local-part prefix: addresses look like `desk+<token>@<domain>` |
| `handyflow.usage.desk-hard-cap.enabled` | off | Switches on plan hard caps for tickets and storage. Leave off until real limits and prices are approved |
| `handyflow.usage.hard-cap.tenants` | empty | Optional list of company ids/slugs to roll caps out to first |
| Multipart upload size | 10 MB (Spring) | Raised from Spring's 1 MB default in `application.yaml`; Desk's own limits (10 MB staff, 5 MB customer) apply on top |

Per-company settings (profile, prefix, reopen window, calendar, SLA, warnings, grid) live in the database and are changed by the company's administrator ([ADMIN-GUIDE.md](ADMIN-GUIDE.md)). Plan tier is set per company by a HandyFlow platform administrator.

## 3. Deploying and upgrading

1. Back up the database.
2. Apply the release; Flyway runs new migrations at startup. **Applied migrations must never be edited.** Desk's migrations are additive (new tables and columns); the exception to watch is V1050, which changes the unique key on `desk_sla_events`, and V1052, which adds a database trigger on `desk_tickets` and back-fills `usage_events` from existing tickets (can take time on a very large table).
3. On first start after V1051 check permissions: roles holding `DESK_MANAGE` or `DESK_ADMIN` received `DESK_VIEW_ALL`; roles with only `DESK_READ` now see fewer tickets. Warn those users.
4. Smoke test (section 7).
5. If the build fails or startup validation reports a column mismatch, read the first error: Hibernate stops at the first mismatch. Known pattern: `CHAR(n)` columns need `@JdbcTypeCode(SqlTypes.CHAR)` on the entity field (this bit `cre_freelancers.currency`; Desk's entities have not hit it).

## 4. Email replies: set-up and operation

Email replies are optional and off until configured.

1. Pick a mail domain a provider can receive mail for, for example `support.example.co.za`, and point its MX records at the provider.
2. In the provider (Mailgun, SendGrid, Postmark or a small forwarder), route every message addressed to `desk+*@<domain>` to an HTTP POST at `https://<your host>/api/v1/desk/portal/inbound-email`, with the header `X-Desk-Inbound-Secret: <secret>`.
3. The JSON body must have: `from`, `fromName`, `to`, `subject`, `text`, `messageId`, and optionally `autoSubmitted` and `precedence` (the `Auto-Submitted` and `Precedence` headers). Providers use their own field names, so a few lines of mapping are normally needed; **no provider adapter exists**.
4. Set `handyflow.desk.inbound-email.secret` (a long random value), `.domain`, and `.prefix` if not `desk`; restart.
5. Test: send a staff reply from a test ticket to your own address, reply to it, and check the reply appears in the thread.

How it behaves: the ticket is found only by the token in the address; a message id already seen is ignored; automatic messages are recorded and ignored; quoted history and signatures are stripped; an empty result is ignored; the reply then follows the portal reply path (resume, reopen or follow-up). Hold the endpoint to HTTPS and, if the provider publishes source addresses, restrict to them at the network edge. The endpoint's limit is 3,000 calls an hour.

Known limits: the sender is not compared with the requester; HTML-only emails arrive empty unless the provider also sends `text`; attachments are dropped; `desk_inbound_messages` grows forever (no clean-up job).

## 5. Reverse proxy warning (read before changing hosting)

The public-page rate limiter identifies the caller by the connection's own address (`request.getRemoteAddr()`). That is correct only when nothing sits between customers and the application. **If you add a reverse proxy, load balancer or WAF, every customer will appear to come from the proxy; the first 20 submissions in an hour (and the other limits) will be shared by everyone, and the public pages will start refusing legitimate customers.** Before adding one, change `RateLimitFilter` to read the forwarded client address, trusting that header only when the request genuinely came from the known proxy. The class Javadoc describes the same hazard.

## 6. Scheduled work

| Job | When | What it does |
|---|---|---|
| SLA sweep (`DeskScheduler.checkDeskSlaBreach`) | Minute 0 of every hour, Africa/Johannesburg | Flags overdue resolution and first response, records misses, sends warning emails for opt-in rules, per ticket once per cycle |

Consequences: a breach flag or warning can arrive up to an hour late. A sweep that fails logs an error and the next hour retries. There is no clean-up or archive job for any Desk table.

## 7. Smoke test after a deploy

1. Sign in as an administrator; open Desk > Settings; the cards load; the portal address is shown.
2. Create a ticket (with impact and urgency); check the reference, the priority from the grid, the SLA deadlines in Details.
3. Reply publicly; confirm the requester receives the email with a working link on the right host.
4. Open the tracking link in a private window; reply; see it in the thread; resolve; check the rating links.
5. Attach a small PDF; download it. Attach a renamed `.exe`; confirm refusal.
6. As a user with only `DESK_READ`, confirm you do not see others' tickets; as a `DESK_VIEW_ALL` user you do.
7. Raise a confidential ticket; confirm a `DESK_VIEW_ALL`-only user gets "not found".
8. Check the catalogue page and the knowledge base page signed out.
9. Check the application log for errors from `Desk*` classes.

## 8. Monitoring

There are no Desk-specific metrics or dashboards. Useful signals:

| Signal | Where | Meaning |
|---|---|---|
| Log lines from `DeskScheduler` / `DeskService` at the top of each hour | application log | The sweep ran; errors mean it did not |
| `Rate limit exceeded for key=desk:...` warnings | application log | Public limits being hit. Many keys from one address: abuse. One shared address for everyone: the proxy problem in section 5 |
| 409 `DESK_TICKET_CAP_REACHED` / `DESK_STORAGE_CAP_REACHED` | application log / support reports | Hard caps are on and a company reached a limit |
| `desk_automation_runs` rows with outcome Failed | database / "What ran recently" | A rule is broken, often because the acting user cannot see the ticket |
| `usage_events` count per company and month | database | Ticket volume per plan |
| `platform_inbox_access_log` | database | Everything HandyFlow staff did in the support inbox |

## 9. Troubleshooting

| Symptom | Likely cause | Action |
|---|---|---|
| Customers cannot submit; "too many requests" for everyone | Proxy in front; shared rate-limit bucket (section 5) | Fix `RateLimitFilter` client address, or remove the proxy; clear rows in the rate-limit table to unblock |
| Emails link to the wrong host | `app.frontend.url` not set | Set it and restart |
| Customers' reply emails do nothing | Email-in not configured, provider mapping wrong, or secret mismatch | Check the provider logs; the endpoint answers 404 when secret or domain is empty and 401 for a wrong or missing secret |
| A person sees fewer tickets than before | Visibility rules (V1051) | Give `DESK_VIEW_ALL`, or add to the team that owns the tickets |
| A ticket "cannot be found" for one user but exists | The user may not see it (visibility), not a bug | Check creator, assignee, approver, team, confidential list |
| SLA never breaches or warns | Sweep not running; or tickets paused; or no warning rules | Check log at the top of the hour; check `paused_at`; check rules |
| Deadlines look 72 hours for every priority | No SLA policy rows for that company | Set all four priorities through `PUT /api/v1/desk/sla` |
| Working-hours SLA not applied | The switch was off when the ticket was created (fixed per ticket) | Only new tickets follow a changed switch |
| Ticket numbers look wrong after a prefix change | Prefix changes affect new tickets only | Expected |
| Upload refused: "could not be scanned" | `scan-required=true` and the scanner is down | Start the scanner or relax the setting |
| Plan warning strip is permanent | Meter above 80% | Review meters under Settings, Plan and usage |
| Automation did not run | Plan lacks advanced automation; ticket confidential or closed; rule inactive; event not a trigger (see BUSINESS-RULES section 14) | Check the run log |
| Report totals differ between two managers | Reports apply each viewer's visibility | Expected |
| Startup stops with a schema validation error naming a column | Entity and database type disagree | Fix the entity annotation (see section 3, step 5); never edit an applied migration |

## 10. Backup, restore and data requests

- Desk data is ordinary tables in the platform database; back it up with the database. Attachment bytes live in the file store, so back that up too.
- Restoring an old backup can reintroduce gaps in ticket numbers (counters restore with it) and re-sends nothing automatically.
- There is no export or erasure tool for one person's data; a developer must query tickets, comments, ratings and files by requester email. Decide a procedure before you need one ([SECURITY-AND-PRIVACY.md](SECURITY-AND-PRIVACY.md) section 8).

## 11. Platform support inbox (HandyFlow staff)

Grants are managed by a superadmin through `GET/PUT/DELETE /api/v1/admin/inbox/grants`; nobody can remove their own access; file access is a separate, deliberate grant (migration V1053 does not carry it over). The access log table is the audit record. See [PLATFORM-INBOX-API-CONTRACT.md](PLATFORM-INBOX-API-CONTRACT.md). No admin screen exists in this repository.
