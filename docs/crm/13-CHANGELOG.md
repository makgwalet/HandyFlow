# CRM: changelog

Built from the migration files, which are the only complete record. Purposes are taken from each file's own header or table names; where a file has no explanation the line says what it creates. Dates are not given because the migration files carry none. For the code history use `git log -- platform/src/main/java/za/co/handyflow/platform/crm`.

## Migrations that belong to the CRM

| Version | What it does |
|---|---|
| V7 | Creates the CRM: customers, contacts, tags, activities |
| V92 | CRM improvements: search vector and index, `updated_at` triggers, unique active email on customers and contacts |
| V93 | The customer 360 view (balances, last activity). **Corrected by V1016** |
| V94 | Import jobs and their row errors |
| V95 | POPIA consent table and retention policy |
| V194 | Consent expiry reminder: `expiry_reminder_sent_at` on consent. (Header still says "rename this file") |
| V195 | Follow-ups |
| V196 | Communications timeline |
| V197 | Pipeline stage on customers |
| V198 | Follow-up outcome and "rescheduled from" link |
| V242 | Customer owner |
| V243 | Deal value on a customer |
| V245 | `POPIA_EXPORT` permission |
| V456 | Lost reason |
| V457 | Task queue (indexes for the open and done queues) |
| V458 | Duplicate dismissals ("not a duplicate" decisions) |
| V459 | Lead source |
| V460 | Task escalation |
| V461 | Sales targets |
| V462 | Custom fields |
| V463 | Saved segments |
| V467 | Opportunities (many deals per company) and company hierarchy |
| V468 | Lead scoring and routing rules |
| V469 | Workflows |
| V470 | Scheduled report emails |
| V471 | CRM audit events |
| V472 | Lead capture keys |
| V473 | Webhooks and their delivery log |
| V474 | Campaigns, members and journey steps |
| V475 | More custom field types (multi-choice, email, url) |
| V1016 | Fixes the 360 figures: outstanding was only overdue invoices, summed the total not what is owed, counted drafts |
| V1017 | `CUSTOMER_EXPORT` permission |
| V1018 | Splits `CUSTOMER_UPDATE` into narrower permissions (`CRM_ADMIN`, `CRM_INTEGRATIONS`, `CRM_AUDIT_READ`, `CRM_TARGETS_MANAGE`, `CUSTOMER_MERGE`) and grants them to every role that holds `SETTINGS_MANAGE` or `CUSTOMER_DELETE`, plus each account's `ADMIN` role. A role that held only `CUSTOMER_UPDATE` does not get them |
| V1019 | `version` column on opportunities, webhooks, workflows and campaigns (optimistic locking) |
| V1020 | Erasure: marks anonymised customers |
| V1021 | Webhook signing secrets stored encrypted (column becomes TEXT); one-off backfill is optional |
| V1022 | Trigram search indexes (skipped if `pg_trgm` is not allowed) |
| V1023 | Webhook outbox: messages saved as rows, sent by a worker, retried, kept 30 days |

**Patch 0392** adds documentation only (`docs/crm`). No migration, no code change.

## Migrations from other modules that touch customers

These are not owned by the CRM but add tables keyed by `customer_id`. They matter for merge and erasure, which refuse when such rows exist.

| Version | Module | What it adds |
|---|---|---|
| V650 | Fuel | Commercial account and delivery sites on top of a CRM customer |
| V988 | Invoicing | The customer's own reference on an invoice |
| V992 | Invoicing | Payment terms agreed with one customer |
| V1001 | Catalogue | The price list a customer buys on |

## Things that changed behaviour (read before upgrading)

- **V1018:** staff who held only `CUSTOMER_UPDATE` lost five tools. See [05](05-PERMISSIONS-AND-ACCESS.md).
- **V1021:** an older build cannot read encrypted secrets. Roll forward, not back.
- **V1023:** webhook messages that waited in memory before an upgrade are lost at the restart; after it they survive.
- **V1016:** customer outstanding balances change on first view, usually upward. Warn finance.

## 0968 (no migration)
- Converting a won lead now checks for an existing customer with the same VAT number, phone or name and needs a written reason to go ahead. New endpoint `GET /customers/{id}/convert-check`; `POST /customers/{id}/convert` takes an optional `overrideReason`. A lead with no match converts exactly as before.

## 0969 (no migration)
- A Leads screen in the CRM sidebar: the Customers list fixed to leads, with Add Lead. Screen only; no server change.
