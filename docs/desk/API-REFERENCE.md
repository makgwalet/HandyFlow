# Desk API reference

Written from the controllers and DTOs (`desk/api`, `desk/dto`) on 2026-12-02. Not exercised against a running server. For field-level shapes beyond what is listed here, read the DTO named in each section; Swagger annotations (`@Operation`) on the controllers carry one-line summaries.

## 1. Conventions

- **Base path:** `/api/v1/desk`. Staff endpoints need a signed-in company user; the `/portal/**` endpoints are public (no sign-in) by design (`SecurityConfig`).
- **Permissions** are Spring authorities, checked with `@PreAuthorize`. Per-ticket visibility is checked *in addition* (see [SECURITY-AND-PRIVACY.md](SECURITY-AND-PRIVACY.md) section 2): a ticket the caller may not see answers `404`, the same as a missing one.
- **Envelope.** JSON replies are `{ "success": boolean, "message": string, "data": ..., "timestamp": ISO-8601 }`. The web client's response interceptor unwraps this once, so screen code uses `response.data`. CSV and file downloads are not wrapped.
- **Errors.** `400` bad input (`DESK_INVALID_INPUT` and the more specific codes in section 8), `401` not signed in, `403` missing permission or plan feature, `404` not found or not visible, `409` a rule refused the move (status, closed ticket, cap, duplicate, conflict), `429` rate limit on public endpoints.
- **Dates** are ISO-8601 instants (UTC) unless a parameter is a plain date (`from`, `to` on reports: `YYYY-MM-DD`).
- **Paging.** `GET /tickets` takes Spring `Pageable` (`page`, `size`, `sort`). The staff screen currently asks for up to 200.

## 2. Tickets (staff)

| Method and path | Permission | Purpose |
|---|---|---|
| `GET /summary` | `DESK_READ` | Counts above the ticket list; respect the caller's visibility |
| `GET /tickets` | `DESK_READ` | List. Filters: `status`, `channel` (`INTERNAL`/`HELPDESK`), `priority`, `type`. Filtered in the query by the visibility rule |
| `GET /tickets/{id}` | `DESK_READ` | One ticket with its comments. Opening a confidential ticket is logged |
| `POST /tickets` | `DESK_MANAGE` | Create (`CreateTicketRequest`) |
| `PUT /tickets/{id}` | `DESK_MANAGE` | Edit subject, description, category, priority, notes (`UpdateTicketRequest`). Not for closed tickets. A priority change recalculates the SLA |
| `POST /tickets/{id}/assign/{userId}` | `DESK_MANAGE` | Assign to an active user of the company |
| `POST /tickets/{id}/action/{action}` | `DESK_MANAGE` | Status move: `START`, `WAIT_CUSTOMER`, `WAIT_THIRD_PARTY`, `RESOLVE`, `CLOSE`, `REOPEN`. Refused with 409 `DESK_INVALID_TRANSITION` from the wrong status, and with `DESK_APPROVAL_PENDING` while an approval is outstanding |
| `POST /tickets/{id}/comments` | `DESK_MANAGE` | Reply (`internal=false`, emailed to the requester if they gave an address) or internal note (`internal=true`). Body up to 10,000 characters |
| `POST /tickets/{id}/classify` | `DESK_MANAGE` | Set type, impact, urgency, and optionally priority with an override reason |
| `POST /tickets/{id}/team` | `DESK_MANAGE` | Put the ticket in a team, or take it out (`teamId` null) |
| `GET /tickets/{id}/restriction` | `DESK_READ` | Confidential marking, access list, and whether the caller may change it |
| `PUT /tickets/{id}/restriction` | `DESK_MANAGE` | Mark or lift confidential (`RestrictionRequest`: `restricted`, `category` HR/PAYROLL/LEGAL/OTHER, up to 25 `accessUserIds`). Only the creator, the assignee, or a `DESK_CONFIDENTIAL` holder |
| `GET /tickets/{id}/access-log` | `DESK_CONFIDENTIAL` | Who opened a confidential ticket or its files |
| `GET /tickets/{id}/sla-events` | `DESK_READ` | Warning and miss history |
| `GET /tickets/{id}/csat` | `DESK_READ` | The customer's rating, if any |
| `GET /tickets/{id}/kb-suggestions` | `DESK_READ` | Up to a few published articles that match the ticket's words |
| `GET /tickets/{id}/records` | `DESK_READ` | Problems, changes and major incidents this ticket is linked to |

**Create rules worth knowing.** `channel` defaults to `HELPDESK`. `ticketType` defaults to `INCIDENT` and must be offered by the company's profile (400 `DESK_TYPE_NOT_ALLOWED`). With both `impact` and `urgency`, priority comes from the company's grid; a different `priority` needs `priorityOverrideReason` (400 `DESK_OVERRIDE_REASON_REQUIRED`). `customerId` must belong to the company (`DESK_CUSTOMER_INVALID`). `assignedTo` and `categoryId` are tenant-checked. `restricted=true` raises it confidential from the first save.

## 3. Setup (staff, mostly administrators)

| Method and path | Permission | Purpose |
|---|---|---|
| `GET /settings` · `PUT /settings` | `DESK_READ` · `DESK_ADMIN` | Operating profile, ticket types offered, portal slug, ticket prefix and example number, reopening window and SLA policy |
| `GET /priority-matrix` · `PUT /priority-matrix` | `DESK_READ` · `DESK_ADMIN` | The 3x3 grid (`PriorityMatrixCell`: impact, urgency, priority) |
| `GET /sla` · `PUT /sla` | `DESK_READ` · `DESK_ADMIN` | Hours per priority (`UpdateSlaPolicyRequest`: priority, firstResponseHours, resolutionHours, both positive) |
| `GET /calendar` · `PUT /calendar` | `DESK_READ` · `DESK_ADMIN` | Working hours, days, time zone, holidays, and the working-hours switch |
| `GET /escalation-rules` · `PUT /escalation-rules` | `DESK_READ` · `DESK_ADMIN` | SLA warning rules (clock, percent, notify target); replaces the whole set, max 10 |
| `GET /categories` | `DESK_READ` | Active categories (for pickers) |
| `GET /categories/all` | `DESK_ADMIN` | All categories with ticket counts |
| `POST /categories` · `PUT /categories/{id}` | `DESK_ADMIN` | Create; rename, recolour (`#RRGGBB`), reorder (0 to 9999), switch off. Duplicate name (ignoring capitals): 409 `DESK_CATEGORY_DUPLICATE` |
| `GET /teams` | `DESK_READ` | Teams and members |
| `POST /teams` · `PUT /teams/{id}` | `DESK_ADMIN` | Create or change a team, its active flag and members (`SaveTeamRequest`) |
| `GET /usage` | `DESK_MANAGE` | Plan, meters, limits, warnings |

## 4. Service catalogue, approvals, attachments, knowledge base

| Method and path | Permission | Purpose |
|---|---|---|
| `GET /catalogue` | `DESK_READ` | Items |
| `POST /catalogue` · `PUT /catalogue/{id}` | `DESK_ADMIN` | Create or change an item (`CatalogueItemRequest`). Items are retired with `active=false`, never deleted |
| `POST /catalogue/{id}/request` | `DESK_MANAGE` | Raise a request on someone's behalf (`CatalogueRequestBody`: requester details and `answers` map) |
| `GET /approvals` | `DESK_MANAGE` | My approval queue (administrators see all) |
| `POST /tickets/{id}/approval` | `DESK_MANAGE` | Approve or decline (`ApprovalDecisionRequest`: `approve`, `comment`; a decline needs a comment). Only the named approver or a Desk administrator; never the requester themselves |
| `GET /tickets/{id}/attachments` | `DESK_READ` | List files on a ticket |
| `POST /tickets/{id}/attachments` | `DESK_MANAGE` | Upload (`multipart/form-data`, optional share flag). See [BUSINESS-RULES.md](BUSINESS-RULES.md) section 10 for the gate |
| `GET /attachments/{attachmentId}/download` | `DESK_READ` | Download (forced save, type decided from the bytes) |
| `POST /attachments/{attachmentId}/sharing` | `DESK_MANAGE` | Show or hide to the customer (`ShareAttachmentRequest`) |
| `DELETE /attachments/{attachmentId}` | `DESK_MANAGE` | Remove for good |
| `GET /kb` · `GET /kb/{id}` | `DESK_READ` | Search / filter by status; one article |
| `POST /kb` · `PUT /kb/{id}` | `DESK_MANAGE` | Create (starts as a draft) / edit (`KbArticleRequest`: title, summary, body up to 20,000, audience) |
| `POST /kb/{id}/status` | `DESK_MANAGE` | Publish, archive, return to draft (`KbStatusRequest`) |

## 5. Problems, changes, major incidents, automation, reports, CSAT

| Method and path | Permission | Purpose |
|---|---|---|
| `GET /records` | `DESK_READ` | Filters: `kind` (`PROBLEM`/`CHANGE`/`MAJOR_INCIDENT`), `status`, `q` (title or number) |
| `GET /records/{id}` | `DESK_READ` | Detail with timeline and linked tickets |
| `POST /records` · `PUT /records/{id}` | `DESK_MANAGE` | Create / edit (`CreateRequest`, `UpdateRequest`). Change needs the Enterprise plan; major incident needs Business or Enterprise (403 otherwise) |
| `POST /records/{id}/transition` | `DESK_MANAGE` | Move status (`TransitionRequest`: status, note) |
| `POST /records/{id}/decision` | `DESK_MANAGE` | Approve or reject a submitted change (named approver only; not the requester) |
| `POST /records/{id}/notes` | `DESK_MANAGE` | Add a timeline note |
| `POST /records/{id}/tickets` · `DELETE /records/{id}/tickets/{ticketId}` | `DESK_MANAGE` | Link (by id or ticket number) / unlink. Max 200; confidential tickets cannot be linked |
| `GET /automation/rules` | `DESK_ADMIN` | List rules |
| `POST /automation/rules` · `PUT /automation/rules/{id}` · `DELETE /automation/rules/{id}` | `DESK_ADMIN` | Manage rules (`RuleRequest`). Creating or switching on needs advanced automation (Business and Enterprise) |
| `GET /automation/runs` | `DESK_MANAGE` | Recent run log, limited to tickets the caller may see |
| `GET /reports?from=&to=` | `DESK_MANAGE` | Report for up to 366 days, not in the future. Enterprise-only blocks are omitted on other plans |
| `GET /reports/tickets.csv?from=&to=` | `DESK_MANAGE` | Tickets created in the period; Enterprise only (403 otherwise); max 5,000 rows (409 `DESK_REPORT_TOO_LARGE`) |
| `GET /csat` | `DESK_MANAGE` | 30-day rating summary: average, share satisfied (4 or 5), responses, spread |

## 6. Public endpoints (no sign-in)

All under `/api/v1/desk/portal`. Limits are per client address and enforced by `RateLimitFilter`.

| Method and path | Limit | Purpose |
|---|---|---|
| `POST /{tenantSlug}/tickets` | 20 / hour | Submit a request. Always HELPDESK, NORMAL priority, unassigned, not confidential; anything else in the body is ignored. Returns reference and tracking token |
| `GET /tickets/{token}` | 120 / 10 min | Track: status, public conversation (internal notes never included), shared files |
| `POST /tickets/{token}/comments` | 30 / hour | Reply. May resume, reopen or start a follow-up (BUSINESS-RULES section 6) |
| `GET /tickets/{token}/rating` · `POST /tickets/{token}/rating` | 30 / hour | Read / set a 1 to 5 rating with optional comment (resolved or closed tickets only; 409 `DESK_CSAT_NOT_YET` before) |
| `GET /tickets/{token}/attachments` · `POST ...` · `GET /tickets/{token}/attachments/{attachmentId}` | 60 / hour upload; 120 / 10 min download | Customer files (5 MB, 10 per ticket, open tickets only) and shared files |
| `GET /{tenantSlug}/catalogue` | 120 / 10 min | Items marked for the customer page (no approver or internal detail) |
| `POST /{tenantSlug}/catalogue/{itemId}/request` | 20 / hour | Submit a request from an item |
| `GET /{tenantSlug}/kb` · `GET /{tenantSlug}/kb/{articleId}` | 240 / 10 min | Search / read published, customer-readable articles |
| `POST /{tenantSlug}/kb/{articleId}/feedback` | 30 / hour | "Did this answer your question?" (`helpful` true/false) |
| `POST /inbound-email` | 3,000 / hour | Mail provider callback. Needs header `X-Desk-Inbound-Secret`; answers 404 until configured (OPERATIONS-RUNBOOK section 4) |

An unknown company address answers `404` "Company not found"; bad input answers `400` with its own message (before patch 0273 every failure looked like "Company not found").

## 7. Platform support inbox

Not under `/desk`. See [PLATFORM-INBOX-API-CONTRACT.md](PLATFORM-INBOX-API-CONTRACT.md).

## 8. Error codes

The server attaches a code to each refusal (`HandyFlowException`); the web screens show the readable `message`. Statuses below were read from the source; where a code is thrown in several places the status shown is the usual one.

| Code | Status | Meaning |
|---|---|---|
| `DESK_INVALID_INPUT` | 400 | A field is missing, too long, or malformed |
| `DESK_INVALID_FORM` | 400 | Catalogue answers do not match the item's form |
| `DESK_OVERRIDE_REASON_REQUIRED` | 400 | Priority differs from the grid with no written reason |
| `DESK_ASSIGNEE_INVALID`, `DESK_CATEGORY_INVALID`, `DESK_CUSTOMER_INVALID`, `DESK_USER_INVALID`, `DESK_TEAM_INVALID`, `DESK_APPROVER_INVALID` | 400 | A referenced record is not in this company, or not usable |
| `DESK_TYPE_NOT_ALLOWED` | 400 | The company's profile does not offer this ticket type |
| `DESK_INVALID_TRANSITION` | 409 | Status action not allowed from the current status |
| `DESK_TICKET_CLOSED` | 409 | Closed ticket cannot be edited, assigned or answered by a customer |
| `DESK_APPROVAL_PENDING`, `DESK_APPROVER_REQUIRED`, `DESK_NO_APPROVAL_PENDING`, `DESK_SELF_APPROVAL`, `DESK_APPROVAL_COMMENT_REQUIRED` | 409 / 400 | Catalogue approval rules (a request waiting for approval cannot be started or resolved; no self-approval; a decline needs a comment) |
| `DESK_NOT_APPROVER` | 403 | Only the named approver or a Desk administrator may decide a catalogue request |
| `DESK_APPROVAL_FORBIDDEN` | 403 | Only the named approver may decide a change record |
| `INVALID_ACTION` | 400 | Unknown status action |
| `NOT_FOUND` | 404 | Ticket, file, article, item, rule or record not found, or not visible to the caller |
| `DESK_CATEGORY_DUPLICATE`, `DESK_TEAM_EXISTS` | 409 | Name already used |
| `DESK_RESTRICTION_FORBIDDEN` | 403 | Only creator, assignee or `DESK_CONFIDENTIAL` may change confidential marking |
| `DESK_RECORD_*` (`LOCKED`, `CONFLICT`, `CLOSED`, `TRANSITION`, `CONFIDENTIAL_TICKET`, `APPROVAL`) | 409 | Problem/change/incident rules; `CONFLICT` means someone else changed it first |
| `DESK_KB_INVALID_MOVE` | 409 | Article status move not allowed |
| `DESK_TICKET_CAP_REACHED`, `DESK_STORAGE_CAP_REACHED` | 409 | Plan hard cap (only when switched on; never for customer-sent items) |
| `DESK_ATTACHMENT_LIMIT` | 409 | Too many files on the ticket |
| `DESK_CSAT_NOT_YET` | 409 | Cannot rate before resolution |
| `DESK_REPORT_TOO_LARGE` | 409 | CSV over 5,000 rows |
| `DESK_FEATURE_NOT_IN_TIER` | 403 | The company's plan does not include the feature (message names the feature and the plan) |
| (rate limit) | 429 | A public endpoint's limit was reached |

## 9. Audit events

Written through the platform audit trail: `DESK_TICKET_CREATED`, `_ASSIGNED`, `_STATUS_CHANGED`, `_PRIORITY_CHANGED`, `_CLASSIFIED`, `_REOPENED`, `_TEAM_CHANGED`, `_RESTRICTION_CHANGED`, `DESK_FOLLOW_UP_CREATED`, `DESK_SLA_POLICY_CHANGED`, `DESK_ESCALATION_RULES_CHANGED`, `DESK_CALENDAR_CHANGED`, `DESK_PRIORITY_MATRIX_CHANGED`, `DESK_PROFILE_CHANGED`, `DESK_TICKET_SETTINGS_CHANGED`, `DESK_CATEGORY_UPDATED`, `DESK_TEAM_CREATED`, `DESK_TEAM_CHANGED`, `DESK_CATALOGUE_ITEM_CREATED`, `DESK_CATALOGUE_ITEM_CHANGED`, `DESK_APPROVAL_APPROVED`, `DESK_APPROVAL_REJECTED`, `DESK_ATTACHMENT_ADDED`, `DESK_ATTACHMENT_SHARING_CHANGED`, `DESK_ATTACHMENT_REMOVED`, `DESK_KB_ARTICLE_CREATED`, `DESK_KB_ARTICLE_CHANGED`, `DESK_RECORD_CREATED`, `DESK_RECORD_UPDATED`, `DESK_RECORD_STATUS_CHANGED`, `DESK_RECORD_APPROVAL`, `DESK_AUTOMATION_RULE_CREATED`, `DESK_AUTOMATION_RULE_UPDATED`, `DESK_AUTOMATION_RULE_DELETED`. (Event names were collected by searching the source; confirm the exact set in `AuditTrailFacade` calls before relying on it for a compliance report.)
