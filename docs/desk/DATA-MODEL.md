# Desk data model

Read from the Flyway migrations in `platform/src/main/resources/db/migration` on 2026-12-02. Applied migrations must never be edited; change the schema with a new migration (the next free number was V1057 at the time of writing; check the folder).

All Desk tables carry `tenant_id` (the company). Every query in the module filters by it. Column lists below are abridged to what matters; the migration is the full truth.

## 1. Overview

```
desk_categories ──┐
desk_teams ──< desk_team_members            desk_catalogue_items
                  │                                  │
desk_tickets ─────┼──< desk_comments                 │ (catalogue_item_id)
   │  │  │  │      ├──< desk_attachments             │
   │  │  │  │      ├──< desk_sla_events              │
   │  │  │  │      ├──< desk_reopen_events           │
   │  │  │  │      ├──< desk_ticket_access           │
   │  │  │  │      ├──< desk_confidential_access_log │
   │  │  │  │      ├──1 desk_csat                    │
   │  │  │  │      └──< desk_record_tickets >── desk_records ──< desk_record_updates
   │  │  │  └ parent_ticket_id (follow-up of an older ticket)
   │  │  └ team_id, assigned_to, approver_id
   │  └ category_id, customer_id
   └ numbers from desk_ticket_counters

Per company (one row or small set): desk_settings, desk_priority_matrix, desk_sla_policies,
  desk_business_calendar, desk_holidays, desk_escalation_rules
Automation: desk_automation_rules ──< desk_automation_runs
Knowledge base: desk_kb_articles
Email-in: desk_inbound_messages
Counters: desk_ticket_counters, desk_record_counters
```

## 2. Tables by migration

| Migration | Patch | Tables created | Tables changed |
|---|---|---|---|
| V36 | original | `desk_categories`, `desk_tickets`, `desk_comments`, `desk_attachments`, `desk_sla_policies` | |
| V145 | original | | `desk_tickets` (+`paused_at`) |
| V1044 | 0274 | `desk_settings`, `desk_priority_matrix` | `desk_tickets` (+type, impact, urgency, override flag and reason) |
| V1045 | 0277 | `desk_business_calendar`, `desk_holidays` | `desk_tickets` (+first-response deadline, first-response breached, SLA hours snapshot, business-hours flag) |
| V1046 | 0278 | `desk_escalation_rules`, `desk_sla_events` | |
| V1047 | 0279 | `desk_catalogue_items` | `desk_tickets` (+catalogue item, approval status, approver, decision fields) |
| V1048 | 0280 | | `desk_attachments` (+storage key, SHA-256, scan status, uploaded-by type, shared; file URL now optional) |
| V1049 | 0281 | `desk_kb_articles` | |
| V1050 | 0282 | `desk_ticket_counters`, `desk_reopen_events` | `desk_settings` (+prefix, reopen window, reopen SLA policy), `desk_tickets` (+parent ticket, reopen count, last reopened), `desk_sla_events` (+`cycle`) |
| V1051 | 0283 | `desk_teams`, `desk_team_members`, `desk_ticket_access`, `desk_confidential_access_log` | `desk_tickets` (+team, restricted flag and category, ...); permissions `DESK_VIEW_ALL`, `DESK_CONFIDENTIAL` |
| V1052 | 0284 | `tier_features` (shared) | trigger `trg_desk_tickets_count` into `usage_events`; `usage_limits` rows (provisional) |
| V1053 | 0285 | admin module: `platform_inbox_grants`, `platform_incident_state`, `platform_incident_notes`, `platform_inbox_access_log` | |
| V1054 | 0289 | `desk_inbound_messages`, `desk_csat` | |
| V1055 | 0290 | `desk_records`, `desk_record_counters`, `desk_record_tickets`, `desk_record_updates` | |
| V1056 | 0292 | `desk_automation_rules`, `desk_automation_runs` | |

## 3. Core tables

### `desk_tickets`

| Column group | Columns | Notes |
|---|---|---|
| Identity | `id`, `tenant_id`, `ticket_number` | Unique per company. New format `PREFIX-YYYY-NNNNNN`; older `TKT-0001` rows are kept |
| Channel | `channel` | `INTERNAL` or `HELPDESK` (check constraint). A channel, not a permission |
| Requester | `requester_name`, `requester_email`, `requester_phone`, `customer_id` | `customer_id` references `customers`, nulled if the customer is deleted |
| Content | `subject`, `description`, `category_id`, `notes`, `tags` | `notes` are internal. The API limits subject to 200 and description to 10,000 characters |
| Classification | `ticket_type`, `impact`, `urgency`, `priority`, `priority_overridden`, `priority_override_reason` | Priority is `LOW`, `NORMAL`, `HIGH`, `URGENT` |
| Status | `status` | `OPEN`, `IN_PROGRESS`, `WAITING_ON_CUSTOMER`, `WAITING_ON_THIRD_PARTY`, `RESOLVED`, `CLOSED` |
| Assignment | `assigned_to`, `team_id` | |
| SLA | `due_at`, `first_response_due_at`, `first_response_at`, `sla_breached`, `first_response_breached`, `sla_first_response_hours`, `sla_resolution_hours`, `sla_business_hours`, `paused_at` | The hours and the business-hours flag are a snapshot taken at creation, so later policy edits do not rewrite history |
| Lifecycle times | `resolved_at`, `closed_at`, `last_reopened_at`, `reopen_count`, `parent_ticket_id` | |
| Catalogue and approval | `catalogue_item_id`, `approval_status`, `approver_id`, `approval_decided_by`, `approval_decided_at`, `approval_comment` | `approval_status` starts `NOT_REQUIRED` |
| Confidential | `restricted`, `restriction_category` | `HR`, `PAYROLL`, `LEGAL`, `OTHER` |
| Portal | `public_token` | Unique, about 244 bits; the secret behind the customer's link and email reply address |
| Audit | `created_by` (null for portal), `created_at`, `updated_at`, `deleted_at`, `version` | Soft delete; optimistic locking via `version` |

Indexes (V36): tenant, status, priority, assignee, token, channel. If ticket volume grows, list and report queries are the first place to look for missing indexes (see [KNOWN-LIMITS-AND-ROADMAP.md](KNOWN-LIMITS-AND-ROADMAP.md)).

### `desk_comments`

Public replies and internal notes. `author_type` is `TEAM` (staff), `CUSTOMER` or `SYSTEM`; an `is_internal` flag hides a row from the customer portal. System notes (approval decisions, reopening, automation "Automation: <rule name>") are comments too.

### `desk_attachments`

One row per file. The bytes live in the platform file store; the row keeps `storage_key`, `sha256`, `scan_status` (`CLEAN` or `SKIPPED`), `uploaded_by_type` (`STAFF` or `CUSTOMER`) and `shared` (customer may see). The original V36 design stored base64 text in the table; V1048 replaced that, and `file_url` is now optional.

### `desk_sla_policies`

One row per company and priority: `first_response_hours`, `resolution_hours`. V36 seeded default rows for one pilot company only (LOW 48/120, NORMAL 24/72, HIGH 8/24, URGENT 2/8). With no row for a priority the code falls back to 72 hours resolution.

### `desk_ticket_counters` and `desk_record_counters`

One row per company and year (records: per company, kind and year). Numbers are taken with one atomic update, never `MAX + 1`, so concurrent creates cannot collide and a deleted ticket's number is never reused.

## 4. Settings tables

| Table | Holds |
|---|---|
| `desk_settings` | One row per company: `operating_profile` (`BUSINESS_HELPDESK` or `IT_ESM`), `ticket_prefix` (2 to 6 capitals, default `HD`), `reopen_window_days` (0 to 90, default 7), `reopen_sla_policy` (`RESTART` or `CONTINUE`) |
| `desk_priority_matrix` | Overrides of the built-in 3x3 grid, one row per company, impact and urgency |
| `desk_business_calendar` | Time zone, work start and end, work days, `use_business_hours` (default off) |
| `desk_holidays` | Dates the working-hours clock skips |
| `desk_escalation_rules` | SLA warning rules: clock (first response or resolution), percent, notify target. At most 10 per company, unique per clock and percent |
| `desk_categories` | Name (unique per company, ignoring capitals), description, colour, sort order, active |
| `desk_teams`, `desk_team_members` | Queues and who is in them (unique per team and user) |
| `desk_catalogue_items` | Name, description, category, type, impact, urgency, `form_json` (up to 20 questions), approval flag and approver, `portal_visible`, `active` |
| `desk_kb_articles` | Title, summary, body, status, audience, author, helpful counts, view count, published date |

## 5. History and log tables

| Table | Purpose |
|---|---|
| `desk_sla_events` | Warnings and misses per ticket, clock and percent, with `cycle` so a reopened ticket can warn again. Unique per ticket, cycle, clock, percent, so a re-run of the sweep cannot duplicate |
| `desk_reopen_events` | Each reopening: previous status, resolution time, reason, the reply that caused it |
| `desk_ticket_access` | The access list of a confidential ticket (unique per ticket and user) |
| `desk_confidential_access_log` | Who opened a confidential ticket or downloaded a file, and when |
| `desk_csat` | One rating per ticket (primary key is the ticket), rating 1 to 5 and comment |
| `desk_inbound_messages` | Message ids already handled, with outcome, so a repeat delivery is ignored. Rows are kept forever (no clean-up job yet) |
| `desk_automation_runs` | One row per rule run: outcome and detail |

## 6. Problem, change and major-incident tables

- `desk_records`: one table for all three kinds (`kind` = `PROBLEM`, `CHANGE`, `MAJOR_INCIDENT`). Common fields: number (unique per company), title, description, status, priority, owner. Problem fields: root cause, workaround, resolution. Major-incident fields: severity, declared at, review. Change fields: change type, risk, planned start and end, implementation, back-out and test plans, approver and approval status and comment.
- `desk_record_tickets`: links between records and tickets (max 200 per record, enforced in the service).
- `desk_record_updates`: the timeline, one row per note or status move.

## 7. Usage metering objects

- Trigger `trg_desk_tickets_count` inserts into the shared `usage_events` table once per new ticket (metric `DESK_TICKETS`, period = South African month, `ON CONFLICT DO NOTHING` on the ticket id). Because `usage_events` is append-only, deleting or closing a ticket never returns a count.
- `usage_limits` (shared) holds the per-tier limits, marked `provisional`. `tier_features` records which tier carries major incident, advanced automation, change management and enterprise reporting.
- Agents, storage and knowledge articles are measured live from other tables, not stored.

## 8. Data lifecycle and retention

| Data | Behaviour today |
|---|---|
| Tickets | Soft-deleted (`deleted_at`); nothing purges them. A closed ticket is read-only for staff and customers |
| Comments, attachments | Removed with the ticket row only by database cascade; staff can delete an attachment for good (no recycle bin) |
| Portal tokens | Never expire or rotate |
| Inbound message ids, automation runs, SLA events, access logs | Kept indefinitely |
| Usage events | Append-only |

There is no retention policy, archive or export-for-erasure routine in the module. If a data-protection request or a retention rule requires one, it needs to be designed; see [SECURITY-AND-PRIVACY.md](SECURITY-AND-PRIVACY.md) section 8.
