# CRM: data model

The module owns 27 tables and reads one view. This document starts with the rules that apply to all of them, then the relationships, then what is kept and for how long, then the generated table dictionary.

## Rules that hold for every table

| Rule | Detail |
|---|---|
| Tenancy | Every table has `tenant_id`. Repositories filter on it. A query without it is a bug. |
| Keys | UUID primary keys. The one exception is `customer_tags`, whose key is the pair `(customer_id, tag)`. |
| Soft delete | `customers`, `contacts`, `crm_opportunities`, `crm_webhooks`, `crm_workflows`, `crm_scoring_rules`, `crm_routing_rules`, `crm_report_schedules` and `crm_campaigns` carry `deleted_at`. A "delete" in the screens sets it; the row stays. Log tables (`crm_audit_events`, `crm_webhook_deliveries`, `customer_activities` and so on) have no `deleted_at`. |
| Optimistic locking | A `version` column on customers, contacts, consent records, opportunities, webhooks, workflows and campaigns. Added to the last four by V1019. A stale save is refused with 409. |
| Timestamps | `created_at` and `updated_at`. Triggers keep `updated_at` current on `customers` and `contacts` (V92); other tables set it in code. |
| JSON | `customers.address` (street, suburb, city, province, postalCode), `customers.custom_values` (custom field values by key), `customer_activities.payload` (before and after detail), `crm_segments.conditions`, `customer_import_jobs.row_errors`. |
| Search | `customers.search_vector` is a generated tsvector over name, email, phone and tax number with a GIN index (V92). V1022 adds trigram indexes (needs the `pg_trgm` extension) for "contains" searches; if the extension is not allowed, the migration skips them and search still works, only slower. |

## Uniqueness the database enforces

| What | How | Why it matters |
|---|---|---|
| One active customer per email in an account | Partial unique index `uq_customers_active_email` on `(tenant_id, email) WHERE deleted_at IS NULL` | A deleted customer does not block a new one with the same email. **Restoring** a customer checks this first and answers with a plain conflict instead of a database error |
| One active contact per email on a customer | `uq_contacts_active_email` on `(customer_id, email) WHERE deleted_at IS NULL` | Same pattern |
| One "not a duplicate" decision per pair | `UNIQUE (tenant_id, pair_key)` on `customer_duplicate_dismissals` | The pair key is stable whichever way round the two are listed |
| One target per salesperson per month | `UNIQUE (tenant_id, owner_id, period)` on `crm_sales_targets` | Setting a target again replaces the amount |
| One capture key hash | `key_hash` is `UNIQUE` | A key looks the account up directly from its hash |

## Relationships

```
customers ──< contacts
    │──< customer_activities        (timeline)
    │──< customer_communications    (calls, emails, meetings)
    │──< customer_followups         (tasks)
    │──< customer_tags
    │──< customer_consent           (POPIA)
    │──< crm_opportunities
    │──< crm_campaign_members >── crm_campaigns ──< crm_journey_steps
    │                                  └──< crm_journey_runs
    │──< crm_workflow_runs >── crm_workflows
    └── parent_customer_id → customers   (company hierarchy, five levels at most)

crm_webhooks ──< crm_webhook_outbox
             └──< crm_webhook_deliveries
```

`customers.parent_customer_id` is the company hierarchy. There is no separate group table. `crm_scoring_rules`, `crm_routing_rules`, `crm_segments`, `crm_custom_fields`, `crm_report_schedules`, `crm_capture_keys`, `crm_sales_targets` and `crm_audit_events` stand on their own and refer to customers or users only by id.

**Foreign keys.** Rows that belong to a customer or to a parent (opportunities to customers, the parent link, campaign members, journey steps and runs to campaigns, webhook deliveries to webhooks, contacts, tags and activities to customers) have database foreign keys on the migrations that define them. References to **users** (`owner_id`, `created_by`, assignees, recipients) and the references on the standalone rule tables are plain `UUID` columns with no foreign key, and `crm_routing_rules.assignee_ids` and `crm_report_schedules.recipient_ids` are comma-separated lists. Treat those as application-enforced: erasing or merging a customer is done through the services, which know about them, not by deleting rows.

## What happens to the data

| Event | Effect on the rows |
|---|---|
| Delete a customer | `deleted_at` is set. Everything else stays. Refused first if the customer has active bookings, branches under it or unpaid invoices. |
| Restore | `deleted_at` cleared, after the email check above. Not possible for an erased customer. |
| **Erase (POPIA)** | The row stays so invoices still point at it. Name becomes "Erased customer"; email, phone, address, tax number, notes, custom values and lost note are cleared, its tags are removed, and `anonymised_at` is set. If it was not already deleted it is marked deleted too. Timeline payloads and notes are blanked. Audit entries keep their line but lose the name and detail. Contacts are overwritten and soft-deleted. Communications are **deleted**. Follow-up notes become "Erased". Opportunities are renamed "Erased opportunity" with notes cleared. **Consent records are kept**, as proof of what was agreed and withdrawn. |
| Merge | The removed record's contacts, tasks, messages, opportunities, campaign places, timeline, branches and tags move to the kept record. The removed record is soft-deleted. Refused if any other table with a `customer_id` column (invoices, bookings and so on) points at it. |
| Webhook message finished | Delivered and given-up messages are removed from the outbox after 30 days. A message still waiting after 30 days is marked given up with "Not sent: the webhook was turned off or suspended". |
| Webhook delivery log | Each attempt is kept 30 days. |
| Journey, workflow and import logs | Kept. The import job keeps its row errors. |
| Task queue "done" view | Shows tasks finished in the last 30 days. The rows are not removed. |
| Audit log | Kept. There is no purge. |

**Retention of personal data** is a separate matter from deleting rows. See [09](09-COMPLIANCE-AND-DATA-PROTECTION.md).

## Migration history

CRM migrations run from V7 to V1023. [13](13-CHANGELOG.md) lists each with what it added. Two things are worth knowing:

- **Three early files carry a stale first line.** V195, V196 and V197 begin with "Rename this file to the actual next Flyway version before running". They were renamed already; the comment is left over and harmless.
- **Types are as created.** The generated dictionary below follows `CREATE TABLE` and `ADD COLUMN`. A later `ALTER COLUMN ... TYPE` is not followed. The one that matters here is `crm_webhooks.secret`, created as `VARCHAR(80)` and changed to `TEXT` by V1021 so it can hold the encrypted form.

## Tables and views the module uses but does not own

<!--GEN:SHARED-->
| Table | Used for |
|---|---|
| `customer_360_summary (view)` | Read-only view that Customer 360 reads to show linked bookings, quotes and invoices (V93, V1016). The CRM may not depend on those modules in code, so it reads them through SQL. |
| `quotes / invoices / bookings` | Read by the data-subject export and by the erasure and delete guards to count active bookings and unpaid invoices. The CRM never writes to them. |
| `customer_receipts / customer_refunds` | Owned by Invoicing (V390, V391). They carry a `customer_id` but are not CRM tables. |
| `permissions / roles / role_permissions` | Where the CRM's authorities are registered and granted. See [05](05-PERMISSIONS-AND-ACCESS.md). |
<!--/GEN:SHARED-->

## Table dictionary

> **Generated** from the migrations by `docs/crm/tools/generate-reference.py`. Purposes are written by hand in the script; columns come from the SQL. Do not edit between the markers.

<!--GEN:TABLES-->
### Customers and leads

#### `customers`

One row per customer or lead. `customer_type` is LEAD or CUSTOMER; `pipeline_stage` applies to leads. Soft-deleted with `deleted_at`; `anonymised_at` marks a POPIA erasure. `custom_values` holds the account's custom fields; `parent_customer_id` is the company hierarchy.  *Created in V7.*

| Column | Type |
|---|---|
| `id` | UUID NOT NULL |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(255) NOT NULL |
| `email` | VARCHAR(255) |
| `phone` | VARCHAR(50) |
| `address` | JSONB |
| `tax_number` | VARCHAR(50) |
| `notes` | TEXT |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |
| `deleted_at` | TIMESTAMP |
| `deleted_by` | UUID |
| `version` | BIGINT NOT NULL |
| `is_supplier` | BOOLEAN (added V33) |
| `customer_type` | VARCHAR(20) (added V92) |
| `status` | VARCHAR(20) (added V92) |
| `search_vector` | TSVECTOR (added V92) |
| `pipeline_stage` | VARCHAR(20) (added V197) |
| `owner_id` | UUID (added V242) |
| `deal_value` | NUMERIC(15, 2) (added V243) |
| `expected_close_date` | DATE (added V243) |
| `lost_reason` | VARCHAR(30) (added V456) |
| `lead_source` | VARCHAR(30) (added V459) |
| `custom_values` | JSONB (added V462) |
| `parent_customer_id` | UUID (added V467) |
| `anonymised_at` | TIMESTAMP (added V1020) |

#### `customer_tags`

Tags on a customer, one row per customer and tag. Tags are lower case and free text per account.  *Created in V92.*

| Column | Type |
|---|---|
| `customer_id` | UUID NOT NULL |
| `tag` | VARCHAR(50) NOT NULL |
| `created_at` | TIMESTAMP NOT NULL |

#### `customer_activities`

The customer timeline: created, edited, stage changed, owner changed, notes, linked bookings, quotes and invoices, marketing consent, retention review. `payload` holds the before and after detail.  *Created in V92.*

| Column | Type |
|---|---|
| `id` | UUID NOT NULL |
| `tenant_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `activity_type` | VARCHAR(50) NOT NULL |
| `payload` | JSONB |
| `note` | TEXT |
| `performed_by` | UUID |
| `created_at` | TIMESTAMP NOT NULL |

#### `customer_duplicate_dismissals`

Pairs of customers someone marked as not duplicates, so they stop appearing on the Duplicates screen (V458).  *Created in V458.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `pair_key` | VARCHAR(80) NOT NULL |
| `customer_a` | UUID NOT NULL |
| `customer_b` | UUID NOT NULL |
| `dismissed_by` | UUID |
| `dismissed_at` | TIMESTAMPTZ NOT NULL |

#### `customer_import_jobs`

One row per import: file name, status PENDING, PROCESSING, DONE or FAILED, counts and the per-row errors.  *Created in V94.*

| Column | Type |
|---|---|
| `id` | UUID NOT NULL |
| `tenant_id` | UUID NOT NULL |
| `status` | VARCHAR(20) NOT NULL |
| `filename` | VARCHAR(255) |
| `total_rows` | INT NOT NULL |
| `created_count` | INT NOT NULL |
| `skipped_count` | INT NOT NULL |
| `error_count` | INT NOT NULL |
| `row_errors` | JSONB |
| `started_at` | TIMESTAMP |
| `completed_at` | TIMESTAMP |
| `created_at` | TIMESTAMP NOT NULL |
| `created_by` | UUID |

### People and follow-up

#### `contacts`

People at a customer, with one primary contact. Soft-deleted.  *Created in V7.*

| Column | Type |
|---|---|
| `id` | UUID NOT NULL |
| `tenant_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `first_name` | VARCHAR(100) NOT NULL |
| `last_name` | VARCHAR(100) NOT NULL |
| `email` | VARCHAR(255) |
| `phone` | VARCHAR(50) |
| `job_title` | VARCHAR(100) |
| `is_primary` | BOOLEAN NOT NULL |
| `notes` | TEXT |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |
| `deleted_at` | TIMESTAMP |
| `deleted_by` | UUID |
| `version` | BIGINT NOT NULL |

#### `customer_communications`

Manual and automatic communication log: call, email, meeting, WhatsApp, SMS, other; inbound or outbound.  *Created in V196.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `type` | VARCHAR(20) NOT NULL |
| `direction` | VARCHAR(10) NOT NULL |
| `summary` | TEXT NOT NULL |
| `occurred_at` | TIMESTAMPTZ NOT NULL |
| `logged_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |

#### `customer_followups`

Follow-ups and tasks on a customer with due date, assignee, priority, outcome and the reminder and escalation flags.  *Created in V195.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `due_date` | DATE NOT NULL |
| `note` | TEXT NOT NULL |
| `assigned_to` | UUID |
| `completed_at` | TIMESTAMPTZ |
| `completed_by` | UUID |
| `reminder_sent_at` | TIMESTAMPTZ |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |
| `outcome` | VARCHAR(20) (added V198) |
| `priority` | VARCHAR(10) (added V457) |
| `escalation_sent_at` | TIMESTAMPTZ (added V460) |

### Sales

#### `crm_opportunities`

Deals on a customer with stage, amount, expected close date, owner and lost reason. Soft-deleted; optimistic locking through `version`.  *Created in V467.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `name` | VARCHAR(255) NOT NULL |
| `stage` | VARCHAR(20) NOT NULL |
| `amount` | NUMERIC(15, 2) NOT NULL |
| `expected_close_date` | DATE |
| `owner_id` | UUID |
| `lost_reason` | VARCHAR(30) |
| `lost_note` | VARCHAR(500) |
| `notes` | TEXT |
| `closed_at` | TIMESTAMPTZ |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |
| `deleted_at` | TIMESTAMPTZ |
| `version` | BIGINT (added V1019) |

#### `crm_sales_targets`

A monthly sales target per owner (V461).  *Created in V461.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `owner_id` | UUID NOT NULL |
| `period` | VARCHAR(7) NOT NULL |
| `amount` | NUMERIC(15, 2) NOT NULL |
| `set_by` | UUID |
| `updated_at` | TIMESTAMPTZ NOT NULL |

### Campaigns

#### `crm_campaigns`

Campaigns with a goal, dates and a status DRAFT, ACTIVE, PAUSED or COMPLETED (V474).  *Created in V474.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `goal` | VARCHAR(500) |
| `status` | VARCHAR(12) NOT NULL |
| `starts_on` | DATE |
| `ends_on` | DATE |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |
| `deleted_at` | TIMESTAMPTZ |
| `version` | BIGINT (added V1019) |

#### `crm_campaign_members`

Customers added to a campaign, their status ADDED, CONTACTED, RESPONDED or CONVERTED and how many journey steps they have had.  *Created in V474.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `campaign_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `status` | VARCHAR(12) NOT NULL |
| `added_at` | TIMESTAMPTZ NOT NULL |
| `status_at` | TIMESTAMPTZ NOT NULL |
| `steps_done` | INTEGER NOT NULL |
| `exited_at` | TIMESTAMPTZ |

#### `crm_journey_steps`

The steps of a campaign's journey: do this many days after the person was added.  *Created in V474.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `campaign_id` | UUID NOT NULL |
| `position` | INTEGER NOT NULL |
| `day_offset` | INTEGER NOT NULL |
| `action` | VARCHAR(20) NOT NULL |
| `step_text` | VARCHAR(500) |
| `action_user` | UUID |

#### `crm_journey_runs`

Log of each journey step run for a member, with its outcome.  *Created in V474.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `campaign_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `step_position` | INTEGER NOT NULL |
| `outcome` | VARCHAR(10) NOT NULL |
| `detail` | VARCHAR(500) |
| `ran_at` | TIMESTAMPTZ NOT NULL |

### Segments and fields

#### `crm_segments`

Saved segments: a name and a list of conditions stored as JSON (V463).  *Created in V463.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(60) NOT NULL |
| `conditions` | JSONB NOT NULL |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |

#### `crm_custom_fields`

Custom fields the account defined, with type, options and whether required (V462, V475).  *Created in V462.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `field_key` | VARCHAR(40) NOT NULL |
| `label` | VARCHAR(60) NOT NULL |
| `field_type` | VARCHAR(20) NOT NULL |
| `required` | BOOLEAN NOT NULL |
| `options` | JSONB |
| `sort_order` | INT NOT NULL |
| `active` | BOOLEAN NOT NULL |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |

### Automation

#### `crm_scoring_rules`

Lead scoring rules: a condition and points between -100 and 100 (V468).  *Created in V468.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `field` | VARCHAR(20) NOT NULL |
| `op` | VARCHAR(10) NOT NULL |
| `value` | VARCHAR(100) NOT NULL |
| `points` | INTEGER NOT NULL |
| `active` | BOOLEAN NOT NULL |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |
| `deleted_at` | TIMESTAMPTZ |

#### `crm_routing_rules`

Lead routing rules, tried in `position` order; assignees are handed leads in turn through `next_index` (V468).  *Created in V468.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `position` | INTEGER NOT NULL |
| `field` | VARCHAR(20) |
| `op` | VARCHAR(10) |
| `value` | VARCHAR(100) |
| `assignee_ids` | TEXT NOT NULL |
| `next_index` | INTEGER NOT NULL |
| `active` | BOOLEAN NOT NULL |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |
| `deleted_at` | TIMESTAMPTZ |

#### `crm_workflows`

Workflows: a trigger, an optional condition and one action (V469).  *Created in V469.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `trigger_event` | VARCHAR(30) NOT NULL |
| `trigger_stage` | VARCHAR(20) |
| `cond_field` | VARCHAR(20) |
| `cond_op` | VARCHAR(10) |
| `cond_value` | VARCHAR(100) |
| `action` | VARCHAR(30) NOT NULL |
| `action_text` | VARCHAR(500) |
| `action_days` | INTEGER |
| `action_user` | UUID |
| `active` | BOOLEAN NOT NULL |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |
| `deleted_at` | TIMESTAMPTZ |
| `version` | BIGINT (added V1019) |

#### `crm_workflow_runs`

Log of each time a workflow ran for a customer, with its outcome.  *Created in V469.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `workflow_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `outcome` | VARCHAR(10) NOT NULL |
| `detail` | VARCHAR(500) |
| `ran_at` | TIMESTAMPTZ NOT NULL |

### Reports

#### `crm_report_schedules`

Scheduled report emails: which report, weekly or monthly, and who receives it (V470).  *Created in V470.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `report_type` | VARCHAR(20) NOT NULL |
| `frequency` | VARCHAR(10) NOT NULL |
| `recipient_ids` | TEXT NOT NULL |
| `active` | BOOLEAN NOT NULL |
| `last_sent_at` | TIMESTAMPTZ |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |
| `deleted_at` | TIMESTAMPTZ |

### Integrations

#### `crm_capture_keys`

Lead capture keys. Only a SHA-256 hash and a 12 character prefix are stored, never the key (V472).  *Created in V472.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `key_hash` | VARCHAR(64) NOT NULL |
| `key_prefix` | VARCHAR(16) NOT NULL |
| `default_source` | VARCHAR(20) NOT NULL |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `last_used_at` | TIMESTAMPTZ |
| `revoked_at` | TIMESTAMPTZ |

#### `crm_webhooks`

Outgoing webhooks: address, signing secret, chosen events, active flag, failure count and suspension (V473).  *Created in V473.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `url` | VARCHAR(500) NOT NULL |
| `secret` | VARCHAR(80) NOT NULL |
| `events` | VARCHAR(200) NOT NULL |
| `active` | BOOLEAN NOT NULL |
| `consecutive_failures` | INTEGER NOT NULL |
| `suspended_at` | TIMESTAMPTZ |
| `last_delivery_at` | TIMESTAMPTZ |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `updated_at` | TIMESTAMPTZ NOT NULL |
| `deleted_at` | TIMESTAMPTZ |
| `version` | BIGINT (added V1019) |

#### `crm_webhook_deliveries`

Log of each delivery attempt to a webhook, kept 30 days.  *Created in V473.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `webhook_id` | UUID NOT NULL |
| `event` | VARCHAR(30) NOT NULL |
| `outcome` | VARCHAR(10) NOT NULL |
| `status_code` | INTEGER |
| `detail` | VARCHAR(300) |
| `sent_at` | TIMESTAMPTZ NOT NULL |

#### `crm_webhook_outbox`

Messages waiting to be sent to webhooks: status PENDING, RETRY, DELIVERED or DEAD, attempts and next attempt (V1023).  *Created in V1023.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `webhook_id` | UUID NOT NULL |
| `event` | VARCHAR(30) NOT NULL |
| `payload` | TEXT NOT NULL |
| `status` | VARCHAR(10) NOT NULL |
| `attempts` | INTEGER NOT NULL |
| `next_attempt_at` | TIMESTAMPTZ NOT NULL |
| `last_status_code` | INTEGER |
| `last_detail` | VARCHAR(300) |
| `last_attempt_at` | TIMESTAMPTZ |
| `delivered_at` | TIMESTAMPTZ |
| `created_at` | TIMESTAMPTZ NOT NULL |

### Compliance

#### `customer_consent`

POPIA consent records per customer: lawful basis, purposes, source, evidence, withdrawal, retention expiry and review (V95).  *Created in V95.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `customer_id` | UUID NOT NULL |
| `lawful_basis` | VARCHAR(50) NOT NULL |
| `purposes` | TEXT NOT NULL |
| `consented_at` | TIMESTAMP NOT NULL |
| `consent_source` | VARCHAR(50) NOT NULL |
| `consent_evidence` | TEXT |
| `withdrawn_at` | TIMESTAMP |
| `withdrawal_reason` | TEXT |
| `retention_expires_at` | TIMESTAMP |
| `last_reviewed_at` | TIMESTAMP |
| `reviewed_by` | UUID |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |
| `version` | BIGINT NOT NULL |
| `expiry_reminder_sent_at` | TIMESTAMPTZ (added V194) |

#### `crm_audit_events`

The CRM audit log: who did what to which record and when (V471).  *Created in V471.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `entity_type` | VARCHAR(30) NOT NULL |
| `entity_id` | UUID |
| `entity_name` | VARCHAR(200) |
| `action` | VARCHAR(30) NOT NULL |
| `detail` | VARCHAR(500) |
| `actor_id` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |

<!--/GEN:TABLES-->
