# CRM: compliance and data protection (POPIA)

This describes what the CRM does with personal information and what it leaves to people. It is a description of the software, not legal advice. Where the code cannot settle a question, it is listed in [12](12-DECISIONS-AND-OPEN-ITEMS.md).

## What personal information the CRM holds

| Data | Where | Who it is about |
|---|---|---|
| Name, email, phone, address, VAT and registration numbers | `customers` | Customers and leads (people and businesses) |
| Contact people: name, role, email, phone | `contacts` | People at a customer |
| Timeline: notes, calls, meetings, emails logged | `customer_communications`, activity rows | Customers, contacts |
| Follow-ups and tasks | `customer_followups`, task queue | Customers; staff as assignees |
| Opportunities | `crm_opportunities` | Customers |
| Consent records | `customer_consent` | Customers |
| Audit lines | `crm_audit_events` | Staff (who did what) |
| Custom fields | `customers.custom_values` (JSON) | Whatever the account chooses to hold. **The account decides what goes in; do not store special personal information (health, beliefs, children's data) without a lawful basis** |

## Consent and lawful basis

Each consent record has a **purpose**, a **lawful basis** (six values), a **source** (web form, import, phone, in person, email), the date given, an optional expiry and, if withdrawn, the date withdrawn.

- Records are never edited into a different meaning. Withdrawing sets the withdrawal date; the row stays as evidence.
- The default retention is **7 years** from the date given; an account can set another period per record.
- **Marketing consent.** CRM campaigns and journeys do **not** email customers: their steps are the four workflow actions (create a task, add a tag, assign an owner, notify the owner) and they do not check consent. Sending marketing email is the Marketing module's job, and it records opt-ins and opt-outs back to the CRM through the CRM facade (`recordMarketingConsentGranted`, `notifyMarketingConsentChanged`). A person who opts out there is noted on their timeline here.
- **Web form.** A lead-capture request with the marketing box ticked records a consent with source `WEB_FORM`. If that record cannot be written the lead is still kept, and the failure is logged (see [08](08-OPERATIONS-RUNBOOK.md#logs)).
- **Import.** The customer import file has no consent columns, so importing a list records **no consent**. People imported this way have no consent record until one is added by hand or through Marketing. The source value `IMPORT` is used when another module (Marketing) passes an opt-in through the CRM facade, not by the customer import file.

## Retention

- A **nightly review at 03:00** finds records whose retention date has passed and **flags them for review**. It does not delete anything. The account's administrators (the platform's tenant admins, not holders of the `CRM_ADMIN` permission) are emailed one summary per account.
- A **03:30 reminder** goes out before a retention date so a decision can be made in time.
- **There is no automatic purge.** Deciding to keep, extend or erase is a person's act. This is a deliberate gap to know about: if nobody acts, data stays past its date. See open item in [12](12-DECISIONS-AND-OPEN-ITEMS.md).

## A person's rights

| Right | How it is met | Permission |
|---|---|---|
| Access | **Export personal data** produces a file of everything held on one customer: details, contacts, timeline, consents, opportunities | `POPIA_EXPORT` |
| Correction | Edit the customer or contact | `CUSTOMER_UPDATE` |
| Objection to marketing | Withdraw the marketing consent record | `CUSTOMER_UPDATE` |
| Deletion | **Erase**, below | `POPIA_ERASE` |

## Erasure

Erasure is the strongest action in the module and **cannot be undone**.

What it does:

1. Wipes the customer's personal fields (name, email, phone, address, numbers).
2. Deletes the customer's logged communications.
3. Anonymises contacts, activities and opportunities (they remain as counts and totals, with no name).
4. **Keeps the consent rows**, so the account can show that consent existed and when it was withdrawn or erased.
5. Marks the customer as anonymised and deleted, so it cannot be restored and does not appear in lists.
6. Writes an audit line and a log line `[CRM][POPIA]` with the user's id.

What blocks it (the person must be told which):

- an active booking for the customer;
- a branch of the customer that still exists;
- an unpaid invoice.

What it does **not** reach:

- **Invoices and accounting records** keep the customer's name where the law requires financial records to be kept. Erasure is blocked while an invoice is unpaid, and the paid ones stay.
- **Backups.** An erased person returns if a backup from before the erasure is restored. See [08](08-OPERATIONS-RUNBOOK.md#backup-restore-and-retention-of-data).
- **Exported files.** Anything already exported, emailed or sent to a webhook receiver is outside the CRM. Webhook messages already delivered contain whatever the event carried at the time.
- **Webhook outbox rows.** Messages queued but not yet sent hold a snapshot of the data; they are sent as they were. Check [`check-crm-health.sql`](check-crm-health.sql) query 1 before an erasure of a person whose changes may still be waiting.

Who can erase: anyone with `POPIA_ERASE`, which only an `ADMIN` can grant. **Nobody else has to approve.** Whether it should need a second person is an open decision.

## Who can see what

See [05](05-PERMISSIONS-AND-ACCESS.md). In short: everyone with `CUSTOMER_READ` sees **all** customers of the account. There is no "only my own". The "mine" filter is a convenience, not a restriction. Staff who should not see everything should not hold `CUSTOMER_READ`.

## Security measures in the code

| Measure | Detail |
|---|---|
| Tenant separation | Every query carries the account id; the module guard refuses the request if the account does not have the CRM |
| Webhook secrets | Stored encrypted (`enc1:` prefix) once the V1021 backfill is run; shown to the user once at creation |
| Webhook sends | Signed; refuse private addresses and redirects; 5 second limit |
| Capture keys | Only a hash and a 12-character prefix are stored; revocable; at most 10 live |
| Capture endpoint | Public, rate limited to 60 a minute per IP, with a hidden trap field |
| Audit | Sensitive actions (merge, erase, export, permission-gated tools, integrations) write `crm_audit_events`; CSV export of the log up to 20,000 lines |
| Export | Customer export is capped at 50,000 rows and requires `CUSTOMER_EXPORT` |

## Known limits you should declare internally

1. No ownership-only visibility.
2. No automatic purge after retention.
3. An audit-write failure is logged and **swallowed**: the action still happens without its audit line.
4. Imported records skip workflows, notifications and the audit log.
5. Erase and merge need no second person.
6. Saved views live in the browser, not the server, so they are not covered by backups or retention.

## Suggested routine for the person responsible

| When | Action |
|---|---|
| Daily | Read the retention summary email; act on flagged records |
| Monthly | Run [`check-crm-permissions.sql`](check-crm-permissions.sql); remove permissions people no longer need. Read the audit log for erasures, exports and merges |
| Quarterly | Review webhook receivers: who still gets customer data, and do they still need it? Revoke old capture keys |
| On request | Export or erase as the person asked, record the date, and keep the record with the backup log |
