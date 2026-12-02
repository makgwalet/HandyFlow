# Desk security and privacy

Written from the source and the audit on 2026-12-02. It describes the controls the code implements. It is not a security certification, a penetration-test result or legal advice; items marked **Gap** are known weaknesses, and nothing here has been tested against a running system by the author.

## 1. Permissions

Permissions are authorities on the signed-in user, granted through roles in user management.

| Permission | Grants | Notes |
|---|---|---|
| `DESK_READ` | Open the Desk screens; read tickets the visibility rule allows; read categories, settings, SLA policy, catalogue, knowledge base, problems and changes | Alone it no longer shows every ticket (section 2) |
| `DESK_MANAGE` | Create and edit tickets, reply, assign, change status, upload and share files, work approvals, create and move problem/change records, write knowledge articles, see reports, usage and automation runs | Counts as an **agent** for the plan meter |
| `DESK_ADMIN` | Settings, priority grid, SLA policy and calendar, warning rules, categories, teams, catalogue items, automation rules | Counts as an agent. Also decides any catalogue approval |
| `DESK_VIEW_ALL` | See every ordinary ticket in the company | Migration V1051 gave it to every role that already held `DESK_MANAGE` or `DESK_ADMIN` |
| `DESK_CONFIDENTIAL` | See every confidential ticket, mark and lift the marking, read the access log | **Given to nobody automatically.** Grant it deliberately (for example to the HR lead) |

Every authenticated endpoint carries `@PreAuthorize`; the table in [API-REFERENCE.md](API-REFERENCE.md) lists each one. The front-end hides sections the person lacks permission for, but only the server's check counts.

## 2. Who can see a ticket

The rule, in full, is in [BUSINESS-RULES.md](BUSINESS-RULES.md) section 8. In summary: ordinary tickets are visible to `DESK_VIEW_ALL` holders, the creator, the assignee, the named approver and members of the assigned team; confidential tickets only to the creator, assignee, approver, the named access list and `DESK_CONFIDENTIAL` holders.

- **INTERNAL is a channel, not an access right.** Raising a ticket on the INTERNAL channel gives nobody extra visibility.
- A ticket you may not see answers **404**, identical to a missing one, on every staff route including files, SLA history, suggestions and approvals.
- List and summary queries apply the rule in SQL, so counts, paging and reports contain only what the caller may see.
- A support session with no user identity (admin impersonation) sees ordinary tickets only if its permissions include `DESK_VIEW_ALL`, and never confidential ones.
- **Gap:** `DESK_VIEW_ALL` is company-wide. There is no department or "Desk environment" scoping for managers. Teams narrow queue-level access only.
- **Gap:** the rule is written twice (repository query and `DeskVisibilitySql`) with no automatic check that they agree.

## 3. Confidential tickets

For sensitive HR, payroll, legal and other matters.

- Raised confidential at creation (staff only) or marked afterwards by the creator, the assignee or a `DESK_CONFIDENTIAL` holder, with a category and up to 25 named people. Only those same people can change or lift it. The public portal can never create one.
- Opening one, and downloading one of its files, is written to `desk_confidential_access_log`; `DESK_CONFIDENTIAL` holders can read the log on the ticket.
- Never emailed to the shared company inbox (new-ticket notice, customer-reply alert for unassigned tickets, SLA warnings); an assigned agent still receives alerts.
- Cannot be linked to problem, change or major-incident records.
- Never returned to HandyFlow platform staff (section 6).
- Marking and lifting leave an audit entry and an internal note on the ticket.
- **Gap:** a ticket created as ordinary and marked confidential afterwards has already existed as ordinary: its first "new ticket" notice may already have gone to the shared inbox. Raise sensitive tickets as confidential from the start (staff New Ticket form, "Confidential" box).
- **Gap:** whoever creates a confidential ticket can change it later; there is no default confidential setting per category.

## 4. The public (no sign-in) surface

Everything under `/api/v1/desk/portal/**` is public by design (`SecurityConfig`).

| Control | Detail |
|---|---|
| Ticket token | Two UUIDs without dashes, about 244 bits; acts as the capability for one ticket: tracking page, reply, rating, files, and the email reply address. Anyone holding the link can act as the customer on that ticket. Staff list responses include the token, so anyone with `DESK_READ` who can see the ticket can open its portal page. **Gap:** tokens never expire or rotate |
| Rate limits | Per client address, in `RateLimitFilter`: submit 20/hour; catalogue request 20/hour; catalogue list 120/10 min; track 120/10 min; reply 30/hour; rating 30/hour; customer file upload 60/hour; file download 120/10 min; knowledge base 240/10 min; article feedback 30/hour; inbound email 3,000/hour. Exceeding returns 429 |
| Forced fields | Anonymous tickets are always HELPDESK, NORMAL, unassigned, no customer link, not confidential. Assignee, priority, channel and customer fields in an anonymous body are ignored |
| Input checks | Lengths (`@Size`), trimmed text, line breaks removed from single-line fields, email format; catalogue answers checked against the item's form before any ticket exists |
| Output | Internal notes, unshared files, approvers and internal settings are never returned. Article and comment text is plain text; the pages never render HTML from users |
| Closed tickets | A customer reply to a closed ticket starts a follow-up; files cannot be added to closed tickets |
| Enumeration | An unknown company address answers 404; unshared or foreign files look like missing files; a draft, archived or staff-only article looks like a missing article |

**Deployment hazard:** the limiter keys on `request.getRemoteAddr()` (counters live in the database, so several application instances share them). That is correct only while no reverse proxy, load balancer or WAF sits in front of the application. Behind one, every customer arrives from the proxy's address and shares one bucket: after 20 submissions in an hour, *nobody* could submit a request. Before putting HandyFlow behind a proxy, `RateLimitFilter` must be changed to read the forwarded address, trusting that header only when the request really came from the known proxy (the class Javadoc says the same). Until then, do not put the public Desk pages behind a proxy without that change.

## 5. Content and file safety

- **Emails:** every user-supplied value is HTML-escaped before it goes into an email (stored HTML injection was a defect found in the audit, fixed in 0273). Links use the configured `app.frontend.url`, not a hard-coded host.
- **Attachments:** size and count limits; allow-list of PDF, PNG, JPEG, Word and Excel; the bytes must match the claimed type; programs and scripts refused under any name; names cleaned; SHA-256 recorded; malware scan on arrival (`documents.scan.provider=clamav` switches on the platform's ClamAV scanner; no scanner is configured by default); `app.desk.attachments.scan-required=true` refuses files that could not be scanned. Downloads are forced to save, with `nosniff` and a sandboxing content policy. **Gap:** nothing rescans stored files when signatures update; deleting a file is permanent.
- **CSV export:** cells beginning `=`, `+`, `-` or `@` are prefixed with an apostrophe to stop spreadsheet formula injection.
- **Inbound email:** off until configured; requires the shared secret in `X-Desk-Inbound-Secret`; matches tickets only by the secret token in the address (never subject or sender); ignores automatic mail; strips quoted history; ignores repeated message ids. **Gap:** the sender is not compared with the requester, so a forwarded email replied to by someone else is accepted; incoming attachments are ignored.
- **Rating links:** a link opens the page with the score ready to confirm and saves nothing, so email scanners cannot rate.

## 6. HandyFlow platform support access

HandyFlow's own staff can monitor INTERNAL tickets through a separate inbox in the admin module (`/api/v1/admin/inbox`; contract in [PLATFORM-INBOX-API-CONTRACT.md](PLATFORM-INBOX-API-CONTRACT.md)). It is not part of a company's Desk screens.

- The admin module cannot read Desk tables; it calls `DeskPlatformFacade`, which returns only INTERNAL tickets that are not deleted and **not confidential**, the public conversation only (never a company's internal notes), and file names, sizes and scan state (content needs a separate call).
- Access needs an active admin whose database role is SUPERADMIN or SUPPORT **and** an unrevoked inbox grant; the role is read from the database, not the token. File content needs a separate file grant and a written reason, and leaves a visible line in the company's thread ("HandyFlow support (name) opened the file x").
- Every list, view, reply, resolve, assign, escalate, note, file open, refused attempt, grant and revoke is written to `platform_inbox_access_log` (failures in their own transaction) and changes also to `admin_audit_log`.
- Assignment and internal notes are stored on the platform side and never visible to the company; replies and resolution appear in the company's thread as "HandyFlow Support (name)".
- **Decision for the owner:** platform staff can see every company's non-confidential INTERNAL tickets, including ordinary staff-to-staff requests never meant for HandyFlow. A cleaner design is an explicit "send to HandyFlow support" flag on the ticket with the inbox showing only flagged tickets; the filter is in one place (`DeskPlatformService.VISIBLE`).
- **Gap:** admin tokens carry SUPERADMIN for everyone, which is why the service checks the database role and grant. The token issue itself is unchanged.

## 7. Audit trail

Create, assign, status, priority, classification, reopening, team, restriction, SLA policy, warning rules, calendar, priority grid, profile and numbering settings, categories, teams, catalogue items, approval decisions, attachment add, share and remove, knowledge article create and change, problem/change/incident create, update, status and approval, and automation rule create, update and delete are written through `AuditTrailFacade`. The complete event list is in [API-REFERENCE.md](API-REFERENCE.md) section 9. Reading tickets is audited only for confidential tickets (access log) and for platform staff.

**Gap:** edits to ticket subject, description or category, and ordinary comments, do not have their own audit events.

## 8. Personal information (POPIA) considerations

Desk stores names, email addresses, phone numbers and free text supplied by customers and staff, and files that may contain anything. This section lists facts relevant to a data-protection review in South Africa; it is not legal advice, and a qualified adviser should decide what applies.

- **What is held:** requester name, email, phone; ticket text and replies; files; ratings and comments; confidential HR, payroll and legal matters when used; rate-limit counters keyed by endpoint and client address, stored in the database.
- **Who can read it:** section 2 and section 3.
- **Retention:** no automatic deletion or archive. Tickets are soft-deleted only. Portal tokens never expire. Inbound message ids, automation runs, SLA events and access logs are kept indefinitely. See [DATA-MODEL.md](DATA-MODEL.md) section 8.
- **Access and correction requests:** there is no "export everything about this person" or "erase this person" routine. A developer would need to query by requester email across tickets, comments and files.
- **Cross-border and sub-processors:** file storage, email delivery and (optional) the mail provider for email-in are platform decisions outside the module; record them in your processing inventory.
- **Minimisation:** the public form asks only name, contact, subject and description; catalogue forms can ask more, so keep item questions to what the service needs.
- **Open questions for the owner:** a retention period per ticket type; whether confidential HR or payroll content may be handled in Desk at all; an erasure and export procedure.

## 9. Hardening checklist for operators

1. Assign `DESK_CONFIDENTIAL` to a named few; review who holds `DESK_VIEW_ALL`.
2. Set `app.frontend.url` correctly (links in every email depend on it).
3. Turn on a virus scanner (`documents.scan.provider=clamav`) and decide on `app.desk.attachments.scan-required`.
4. If using email-in, set a long random `handyflow.desk.inbound-email.secret`, serve the endpoint over HTTPS only, and restrict it at the proxy to the provider's addresses if the provider publishes them.
5. **Before adding any proxy or load balancer:** change `RateLimitFilter` to use the forwarded client address (see section 4), or the public pages will lock all customers out together.
6. Keep `handyflow.usage.desk-hard-cap.enabled` off until real limits and prices are approved.
7. Confirm only intended HandyFlow staff hold inbox and file grants.
8. Record a retention decision and an access/erasure procedure (section 8).
