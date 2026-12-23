# CRM: API reference

> **Generated** from the controllers by `docs/crm/tools/generate-reference.py`. Do not edit by hand: change the code, then run the script.

130 endpoints in 26 controllers. Paths are shown in full. Every response is wrapped as `ApiResponse<T>` (`success`, `data`, `message`) except file downloads (CSV, PDF). Errors come back with an HTTP status and a message; some also carry a code (see [06-BUSINESS-RULES.md](06-BUSINESS-RULES.md#refusals-and-their-codes)).

## How to read the permission column

- A name in backticks means the caller needs that authority. `or` means any one of the listed authorities is enough.
- Every path under `/api/v1/crm/` is also behind the CRM module guard: an account without the CRM module is refused, whatever the permission. The one exception is the public lead capture endpoint, which has no logged-in account.
- A list of customers, and most customer actions, are limited by ownership only when the caller asks (`mine=true`). Holding `CUSTOMER_READ` shows every customer in the account.

## Contents

- [Customers and leads: list, create, edit, delete and restore, tags, owner, deal, pipeline stage, convert, bulk change, duplicates](#customers-and-leads-list-create-edit-delete-and-restore-tags-owner-deal-pipeline-stage-convert-bulk-change-duplicates) (25)
- [Contact people on a customer](#contact-people-on-a-customer) (5)
- [Communication log on a customer (calls, emails, meetings)](#communication-log-on-a-customer-calls-emails-meetings) (3)
- [Follow-ups on a customer](#follow-ups-on-a-customer) (5)
- [Task queue across all customers](#task-queue-across-all-customers) (2)
- [Opportunities (deals) and their summary](#opportunities-deals-and-their-summary) (6)
- [Opportunity CSV export](#opportunity-csv-export) (1)
- [Company groups: parent and branch companies](#company-groups-parent-and-branch-companies) (3)
- [Saved segments and their export](#saved-segments-and-their-export) (7)
- [Custom fields defined by the account](#custom-fields-defined-by-the-account) (3)
- [CSV and Excel import of customers](#csv-and-excel-import-of-customers) (2)
- [CSV export of customers](#csv-export-of-customers) (2)
- [Merging two customers into one](#merging-two-customers-into-one) (2)
- [Customer profile as a PDF](#customer-profile-as-a-pdf) (1)
- [POPIA consent records and retention review](#popia-consent-records-and-retention-review) (5)
- [POPIA data-subject export and erasure](#popia-data-subject-export-and-erasure) (3)
- [Public lead capture endpoint and the keys that authorise it](#public-lead-capture-endpoint-and-the-keys-that-authorise-it) (4)
- [Lead scoring rules and scores](#lead-scoring-rules-and-scores) (5)
- [Lead routing rules](#lead-routing-rules) (6)
- [Automation workflows](#automation-workflows) (5)
- [Campaigns, members and journeys](#campaigns-members-and-journeys) (12)
- [Outgoing webhooks, delivery log and outbox](#outgoing-webhooks-delivery-log-and-outbox) (9)
- [Funnel, source and forecast reports](#funnel-source-and-forecast-reports) (3)
- [Scheduled report emails](#scheduled-report-emails) (6)
- [Sales targets and progress](#sales-targets-and-progress) (3)
- [CRM audit log and its export](#crm-audit-log-and-its-export) (2)

## Customers and leads: list, create, edit, delete and restore, tags, owner, deal, pipeline stage, convert, bulk change, duplicates

Controller: `CustomerController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customers` | `CUSTOMER_READ` | List active customers with optional search, pagination, and ownership filter |
| POST | `/api/v1/crm/customers/bulk` | `CUSTOMER_UPDATE` | Add or remove a tag, or set the owner, on up to 200 customers; says which ones could not be changed |
| GET | `/api/v1/crm/customers/matching-ids` | `CUSTOMER_READ` | The ids of everything the list shows for this search and filters (at most 2000), for select-all-matching |
| POST | `/api/v1/crm/customers/bulk/delete` | `CUSTOMER_DELETE` | Delete up to 200 customers (restorable); says which ones were refused and why |
| GET | `/api/v1/crm/customers/tags` | `CUSTOMER_READ` | The tags this account uses, with how many customers carry each (most used first, at most 200) |
| GET | `/api/v1/crm/customers/duplicates` | `CUSTOMER_READ` | Groups of customers that look like the same business entered more than once |
| POST | `/api/v1/crm/customers/duplicates/dismiss` | `CUSTOMER_UPDATE` | Mark these customers as not duplicates of each other |
| GET | `/api/v1/crm/customers/pipeline` | `CUSTOMER_READ` | Active leads with their pipeline stage, deal value and owner (pipeline board) |
| GET | `/api/v1/crm/customers/{id}` | `CUSTOMER_READ` | Get a single active customer by ID |
| GET | `/api/v1/crm/customers/deleted` | `CUSTOMER_DELETE` | List soft-deleted customers (restorable) |
| POST | `/api/v1/crm/customers` | `CUSTOMER_CREATE` | Create a new customer or lead |
| PUT | `/api/v1/crm/customers/{id}` | `CUSTOMER_UPDATE` | Update customer details |
| DELETE | `/api/v1/crm/customers/{id}` | `CUSTOMER_DELETE` | Soft-delete a customer (restorable) |
| POST | `/api/v1/crm/customers/{id}/restore` | `CUSTOMER_DELETE` | Restore a previously soft-deleted customer |
| GET | `/api/v1/crm/customers/{id}/activities` | `CUSTOMER_READ` | Get paginated activity timeline for a customer |
| POST | `/api/v1/crm/customers/{id}/notes` | `CUSTOMER_UPDATE` | Add a timestamped note to the customer's activity timeline |
| PUT | `/api/v1/crm/customers/{id}/tags/{tag}` | `CUSTOMER_UPDATE` | Add a tag to a customer |
| DELETE | `/api/v1/crm/customers/{id}/tags/{tag}` | `CUSTOMER_UPDATE` | Remove a tag from a customer |
| GET | `/api/v1/crm/customers/{id}/360` | `CUSTOMER_READ` | Customer 360 — linked booking and invoice summary |
| PATCH | `/api/v1/crm/customers/{id}/owner` | `CUSTOMER_UPDATE` | Reassign (or unassign, with a null ownerId) a customer's owner |
| PATCH | `/api/v1/crm/customers/{id}/deal` | `CUSTOMER_UPDATE` | Update a customer's deal value and/or expected close date |
| GET | `/api/v1/crm/customers/{id}/stage` | `CUSTOMER_READ` | Get a lead's current pipeline stage |
| GET | `/api/v1/crm/customers/{id}/convert-check` | `CUSTOMER_UPDATE` | The existing customers this lead looks like (same VAT number, phone or name). Read only |
| POST | `/api/v1/crm/customers/{id}/convert` | `CUSTOMER_UPDATE` | Convert a won lead into a customer (same record). Optional body `{ "overrideReason": "..." }`, required (409 otherwise) when the lead looks like an existing customer |
| POST | `/api/v1/crm/customers/{id}/undo-convert` | `CUSTOMER_UPDATE` | Undo a conversion: the customer becomes a lead again (refused while it has active bookings or unpaid invoices) |
| PATCH | `/api/v1/crm/customers/{id}/stage` | `CUSTOMER_UPDATE` | Change a lead's pipeline stage — only valid for LEAD-type customers |

## Contact people on a customer

Controller: `ContactController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customers/{customerId}/contacts` | `CUSTOMER_READ` | List a customer's contacts, main contact first |
| POST | `/api/v1/crm/customers/{customerId}/contacts` | `CUSTOMER_UPDATE` | Add a contact (the first one becomes the main contact) |
| PUT | `/api/v1/crm/customers/{customerId}/contacts/{id}` | `CUSTOMER_UPDATE` | Edit a contact |
| POST | `/api/v1/crm/customers/{customerId}/contacts/{id}/primary` | `CUSTOMER_UPDATE` | Make this the customer's main contact |
| DELETE | `/api/v1/crm/customers/{customerId}/contacts/{id}` | `CUSTOMER_UPDATE` | Remove a contact (soft delete). Removing the main contact promotes the earliest-added one. |

## Communication log on a customer (calls, emails, meetings)

Controller: `CustomerCommunicationController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customers/{customerId}/communications` | `CUSTOMER_READ` | List communication history for a customer, most recent first |
| POST | `/api/v1/crm/customers/{customerId}/communications` | `CUSTOMER_UPDATE` | Log a call, email, meeting, or other communication with a customer |
| DELETE | `/api/v1/crm/customers/{customerId}/communications/{id}` | `CUSTOMER_UPDATE` | Delete a logged communication (e.g. logged in error) |

## Follow-ups on a customer

Controller: `CustomerFollowUpController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customers/{customerId}/followups` | `CUSTOMER_READ` | List follow-ups for a customer, soonest due date first |
| POST | `/api/v1/crm/customers/{customerId}/followups` | `CUSTOMER_UPDATE` | Schedule a follow-up on a customer |
| POST | `/api/v1/crm/customers/{customerId}/followups/{id}/complete` | `CUSTOMER_UPDATE` | Mark a follow-up done, recording its outcome — reschedules create a linked new follow-up |
| POST | `/api/v1/crm/customers/{customerId}/followups/{id}/reopen` | `CUSTOMER_UPDATE` | Undo a mistaken complete |
| DELETE | `/api/v1/crm/customers/{customerId}/followups/{id}` | `CUSTOMER_UPDATE` | Delete a follow-up |

## Task queue across all customers

Controller: `CrmTaskController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/tasks` | `CUSTOMER_READ` | The task queue: open tasks (default) or tasks finished in the last 30 days (done=true). mine=true limits it to tasks assigned to you |
| PATCH | `/api/v1/crm/tasks/{id}` | `CUSTOMER_UPDATE` | Reassign, snooze (new due date) or change the priority of an open task |

## Opportunities (deals) and their summary

Controller: `OpportunityController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/opportunities` | `CUSTOMER_READ` | List opportunities; narrow to one company with customerId, or to open ones with openOnly=true |
| GET | `/api/v1/crm/opportunities/summary` | `CUSTOMER_READ` | Open pipeline, weighted forecast and wins across all opportunities |
| POST | `/api/v1/crm/opportunities` | `CUSTOMER_UPDATE` | Create an opportunity for a company (starts in Prospecting) |
| PUT | `/api/v1/crm/opportunities/{id}` | `CUSTOMER_UPDATE` | Edit an opportunity's details |
| PATCH | `/api/v1/crm/opportunities/{id}/stage` | `CUSTOMER_UPDATE` | Move an opportunity to another stage (a lost reason is required to close as lost) |
| DELETE | `/api/v1/crm/opportunities/{id}` | `CUSTOMER_UPDATE` | Delete an opportunity |

## Opportunity CSV export

Controller: `OpportunityExportController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/opportunities/export/csv` | `CUSTOMER_EXPORT` | Export opportunities as CSV (all, or open ones only with openOnly=true); UTF-8 with BOM for Excel |

## Company groups: parent and branch companies

Controller: `CompanyHierarchyController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/hierarchy/groups` | `CUSTOMER_READ` | Every company that belongs to a group (has a parent or branches) |
| GET | `/api/v1/crm/hierarchy/{id}` | `CUSTOMER_READ` | A company with its parents, direct branches and the opportunities of the whole group |
| PUT | `/api/v1/crm/hierarchy/{id}/parent` | `CUSTOMER_UPDATE` | Put a company under another company, or make it top-level with parentId null |

## Saved segments and their export

Controller: `SegmentController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/segments` | `CUSTOMER_READ` | The account's segments, each with how many customers are in it now |
| POST | `/api/v1/crm/segments` | `CUSTOMER_UPDATE` | Save a segment |
| PUT | `/api/v1/crm/segments/{id}` | `CUSTOMER_UPDATE` | Rename a segment or change its conditions |
| DELETE | `/api/v1/crm/segments/{id}` | `CUSTOMER_UPDATE` | Delete a segment (the customers in it are not touched) |
| POST | `/api/v1/crm/segments/preview` | `CUSTOMER_READ` | Who would match these conditions, without saving them |
| GET | `/api/v1/crm/segments/{id}/members` | `CUSTOMER_READ` | The customers in a segment (first 200, plus the total) |
| GET | `/api/v1/crm/segments/{id}/export/csv` | `CUSTOMER_EXPORT` | Every customer in a segment as CSV (UTF-8 with BOM for Excel; at most 50,000) |

## Custom fields defined by the account

Controller: `CustomFieldController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/custom-fields` | `CUSTOMER_READ` | The account's custom fields (active ones, or all with includeInactive=true) |
| POST | `/api/v1/crm/custom-fields` | `CRM_ADMIN` | Add a custom field |
| PUT | `/api/v1/crm/custom-fields/{id}` | `CRM_ADMIN` | Rename, reorder, make required, change the options of, or switch off a custom field |

## CSV and Excel import of customers

Controller: `CustomerImportController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| POST | `/api/v1/crm/customers/import` | `CUSTOMER_CREATE` | Start importing customers from a CSV file (comma, semicolon or tab separated) or the first sheet of an Excel .xlsx file; returns the job to poll |
| GET | `/api/v1/crm/customers/import/{jobId}` | `CUSTOMER_CREATE` | Where an import stands, with the reason for every row that was skipped |

## CSV export of customers

Controller: `CustomerExportController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customers/export/csv` | `CUSTOMER_EXPORT` | Export active customers as CSV (UTF-8 with BOM for Excel compatibility) |
| GET | `/api/v1/crm/customers/export/csv/all` | `CUSTOMER_EXPORT` or `CUSTOMER_DELETE` | Export all customers including deleted (admin / POPIA use) |

## Merging two customers into one

Controller: `CustomerMergeController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customer-merge/preview` | `CUSTOMER_READ` | What merging would do: the fields that differ, what moves, and anything that blocks it |
| POST | `/api/v1/crm/customer-merge` | `CUSTOMER_MERGE` | Merge the second customer into the first and remove it |

## Customer profile as a PDF

Controller: `CustomerProfilePdfController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customers/{id}/profile.pdf` | `CUSTOMER_READ` | Download a customer profile as PDF |

## POPIA consent records and retention review

Controller: `CustomerConsentController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customers/{id}/consent` | `CUSTOMER_READ` | Get active POPIA consent record for a customer |
| GET | `/api/v1/crm/customers/{id}/consent/history` | `CUSTOMER_READ` | Get full POPIA consent history for a customer |
| POST | `/api/v1/crm/customers/{id}/consent` | `CUSTOMER_UPDATE` | Record POPIA consent for a customer |
| DELETE | `/api/v1/crm/customers/{id}/consent` | `CUSTOMER_UPDATE` | Withdraw POPIA consent for a customer |
| POST | `/api/v1/crm/customers/consent/{consentId}/review` | `CUSTOMER_UPDATE` | Record that a retention review was performed |

## POPIA data-subject export and erasure

Controller: `PopiaExportController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/customers/{id}/popia-export` | `POPIA_EXPORT` | Generate POPIA data subject export — full personal data + processing history |
| GET | `/api/v1/crm/customers/{id}/popia-export.pdf` | `POPIA_EXPORT` | Generate POPIA data subject export as a human-readable PDF |
| POST | `/api/v1/crm/customers/{id}/erase` | `POPIA_ERASE` | Erase a customer's personal data under POPIA (irreversible) |

## Public lead capture endpoint and the keys that authorise it

Controller: `LeadCaptureController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| POST | `/api/v1/public/crm/leads` | public (key and rate limit) | Send in a lead. Header X-Crm-Key is a lead capture key. Answers CREATED, DUPLICATE (already on file) or IGNORED |
| GET | `/api/v1/crm/integrations/keys` | `CRM_INTEGRATIONS` | The lead capture keys (never the keys themselves) |
| POST | `/api/v1/crm/integrations/keys` | `CRM_INTEGRATIONS` | Make a lead capture key. The key is shown once in this answer and cannot be shown again |
| DELETE | `/api/v1/crm/integrations/keys/{id}` | `CRM_INTEGRATIONS` | Revoke a lead capture key. Takes effect at once and cannot be undone |

## Lead scoring rules and scores

Controller: `LeadScoringController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/scoring/rules` | `CUSTOMER_READ` | The scoring rules |
| POST | `/api/v1/crm/scoring/rules` | `CRM_ADMIN` | Add a scoring rule |
| PUT | `/api/v1/crm/scoring/rules/{id}` | `CRM_ADMIN` | Change a scoring rule |
| DELETE | `/api/v1/crm/scoring/rules/{id}` | `CRM_ADMIN` | Delete a scoring rule |
| GET | `/api/v1/crm/scoring/scores` | `CUSTOMER_READ` | Score, band and reasons for every active lead |

## Lead routing rules

Controller: `LeadRoutingController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/routing/rules` | `CUSTOMER_READ` | The routing rules, in the order they are tried |
| POST | `/api/v1/crm/routing/rules` | `CRM_ADMIN` | Add a routing rule (goes last) |
| PUT | `/api/v1/crm/routing/rules/{id}` | `CRM_ADMIN` | Change a routing rule |
| DELETE | `/api/v1/crm/routing/rules/{id}` | `CRM_ADMIN` | Delete a routing rule |
| PUT | `/api/v1/crm/routing/order` | `CRM_ADMIN` | Set the order the rules are tried in |
| POST | `/api/v1/crm/routing/run` | `CRM_ADMIN` | Give every open lead without an owner to the first rule that fits |

## Automation workflows

Controller: `WorkflowController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/workflows` | `CUSTOMER_READ` | The workflows |
| POST | `/api/v1/crm/workflows` | `CRM_ADMIN` | Add a workflow |
| PUT | `/api/v1/crm/workflows/{id}` | `CRM_ADMIN` | Change a workflow |
| DELETE | `/api/v1/crm/workflows/{id}` | `CRM_ADMIN` | Delete a workflow |
| GET | `/api/v1/crm/workflows/runs` | `CUSTOMER_READ` | The most recent times workflows ran (default 50, at most 200) |

## Campaigns, members and journeys

Controller: `CampaignController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/campaigns` | `CUSTOMER_READ` | The campaigns, with how many people have been contacted, responded and converted |
| POST | `/api/v1/crm/campaigns` | `CUSTOMER_UPDATE` | Add a campaign (starts as a draft) |
| PUT | `/api/v1/crm/campaigns/{id}` | `CUSTOMER_UPDATE` | Change a campaign's name, goal or dates |
| PUT | `/api/v1/crm/campaigns/{id}/status` | `CUSTOMER_UPDATE` | Start, pause, resume or finish a campaign |
| DELETE | `/api/v1/crm/campaigns/{id}` | `CUSTOMER_UPDATE` | Delete a campaign (not while it is running) |
| GET | `/api/v1/crm/campaigns/{id}/steps` | `CUSTOMER_READ` | The journey steps |
| PUT | `/api/v1/crm/campaigns/{id}/steps` | `CUSTOMER_UPDATE` | Replace the journey steps (the campaign must not be running) |
| GET | `/api/v1/crm/campaigns/{id}/people` | `CUSTOMER_READ` | The people in a campaign |
| POST | `/api/v1/crm/campaigns/{id}/people` | `CUSTOMER_UPDATE` | Add people by name, or everyone a segment matches now |
| PUT | `/api/v1/crm/campaigns/{id}/people/{memberId}/status` | `CUSTOMER_UPDATE` | Record that someone was contacted, responded or converted |
| DELETE | `/api/v1/crm/campaigns/{id}/people/{memberId}` | `CUSTOMER_UPDATE` | Take someone out of a campaign |
| GET | `/api/v1/crm/campaigns/{id}/runs` | `CUSTOMER_READ` | The most recent journey steps that ran (default 50, at most 200) |

## Outgoing webhooks, delivery log and outbox

Controller: `WebhookController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/integrations/webhooks` | `CRM_INTEGRATIONS` | The webhooks (never their secrets) |
| POST | `/api/v1/crm/integrations/webhooks` | `CRM_INTEGRATIONS` | Add a webhook. The signing secret is shown once in this answer. Each message carries X-HandyFlow-Signature: sha256=<HMAC-SHA256 of the body>, and X-HandyFlow-Timestamp with X-HandyFlow-Signature-V2: sha256=<HMAC-SHA256 of timestamp.body> so a receiver can refuse old (replayed) messages |
| PUT | `/api/v1/crm/integrations/webhooks/{id}` | `CRM_INTEGRATIONS` | Change a webhook. Saving it also clears a suspension |
| DELETE | `/api/v1/crm/integrations/webhooks/{id}` | `CRM_INTEGRATIONS` | Delete a webhook |
| POST | `/api/v1/crm/integrations/webhooks/{id}/rotate-secret` | `CRM_INTEGRATIONS` | Replace the signing secret. The new one is shown once and the old one stops working at once |
| POST | `/api/v1/crm/integrations/webhooks/{id}/test` | `CRM_INTEGRATIONS` | Send a test message now and say how it went |
| GET | `/api/v1/crm/integrations/webhooks/deliveries` | `CRM_INTEGRATIONS` | The most recent attempts (default 50, at most 200; kept for 30 days) |
| GET | `/api/v1/crm/integrations/webhooks/messages/failed` | `CRM_INTEGRATIONS` | Messages that did not get through, or are waiting for another try (newest 50; kept for 30 days) |
| POST | `/api/v1/crm/integrations/webhooks/messages/{id}/resend` | `CRM_INTEGRATIONS` | Send a failed message again, with a fresh set of attempts and the same delivery id |

## Funnel, source and forecast reports

Controller: `CrmReportingController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/reports/sources` | `CUSTOMER_READ` | Leads, wins and win rate for each lead source |
| GET | `/api/v1/crm/reports/lost-reasons` | `CUSTOMER_READ` | Lost leads grouped by the reason recorded, with count and deal value |
| GET | `/api/v1/crm/reports/funnel` | `CUSTOMER_READ` | Lead funnel report — stage reach counts, stage-to-stage conversion rates, and average time-in-stage |

## Scheduled report emails

Controller: `ReportScheduleController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/report-schedules` | `CUSTOMER_READ` | The scheduled reports |
| POST | `/api/v1/crm/report-schedules` | `CUSTOMER_UPDATE` | Schedule a report |
| PUT | `/api/v1/crm/report-schedules/{id}` | `CUSTOMER_UPDATE` | Change a scheduled report |
| DELETE | `/api/v1/crm/report-schedules/{id}` | `CUSTOMER_UPDATE` | Delete a scheduled report |
| GET | `/api/v1/crm/report-schedules/preview` | `CUSTOMER_READ` | What a report says right now |
| POST | `/api/v1/crm/report-schedules/{id}/send` | `CUSTOMER_UPDATE` | Send the report now, as well as on its schedule |

## Sales targets and progress

Controller: `CrmTargetController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/targets` | `CUSTOMER_READ` | Each salesperson's target and wins for a month (period=YYYY-MM) |
| PUT | `/api/v1/crm/targets` | `CRM_TARGETS_MANAGE` | Set or replace one salesperson's target for a month |
| DELETE | `/api/v1/crm/targets` | `CRM_TARGETS_MANAGE` | Remove one salesperson's target for a month |

## CRM audit log and its export

Controller: `CrmAuditController`

| Method | Path | Permission | What it does |
|---|---|---|---|
| GET | `/api/v1/crm/audit` | `CRM_AUDIT_READ` | Search the audit log, newest first (page size default 50, at most 100) |
| GET | `/api/v1/crm/audit/csv` | `CRM_AUDIT_READ` | The audit log as CSV, with the same filters as the search (at most 20,000 lines) |

