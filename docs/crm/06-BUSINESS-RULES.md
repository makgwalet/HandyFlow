# CRM: business rules

Every rule the code enforces, with the limit or message a person will see. Each section names the class that holds the rule so the test and the code can be found. Messages are quoted as the code writes them.

Contents: [1 Customers and leads](#1-customers-and-leads) · [2 The lead pipeline](#2-the-lead-pipeline) · [3 Opportunities](#3-opportunities) · [4 Contacts, communications and follow-ups](#4-contacts-communications-and-follow-ups) · [5 Company groups](#5-company-groups) · [6 Duplicates and merging](#6-duplicates-and-merging) · [7 Import, export and bulk change](#7-import-export-and-bulk-change) · [8 Custom fields](#8-custom-fields) · [9 Segments](#9-segments) · [10 Lead capture](#10-lead-capture) · [11 Scoring, routing and workflows](#11-scoring-routing-and-workflows) · [12 Campaigns and journeys](#12-campaigns-and-journeys) · [13 Webhooks](#13-webhooks) · [14 Audit log](#14-audit-log) · [15 Reports and targets](#15-reports-and-targets) · [16 Consent, retention, export and erasure](#16-consent-retention-export-and-erasure) · [Limits at a glance](#limits-at-a-glance) · [Refusals and their codes](#refusals-and-their-codes)

---

## 1. Customers and leads

**Classes:** `CustomerService`, `Customer` (entity), `CustomerUpdateRules`, `TagRules`, `DuplicateRules`, `CustomerNameSimilarityChecker`, `CustomerGate`.

### 1.1 Creating a record

| Field | Rule |
|---|---|
| Name | Required, at most 255 characters |
| Email | Optional. Valid format, at most 255 characters. Stored lower case. **Unique among active customers in the account** |
| Phone | Optional. Must start with `+` or `0`, then 7 to 20 digits, spaces or hyphens |
| VAT number | Optional. Exactly 10 digits |
| Address | Optional. Street (255), suburb (100), city (100), province (one of the nine South African provinces), postal code |
| Notes | At most 5,000 characters |
| Type | `LEAD` or `CUSTOMER`. **If nothing is sent the record is a CUSTOMER** |
| Lead source | Optional (see the list in the [glossary](14-GLOSSARY.md)) |
| Tags | At most 20, each at most 50 characters |
| Custom fields | Checked against the account's fields (section 8) |

On creation: status is `ACTIVE`; a lead starts at stage `NEW`; **the owner is whoever created it** (a record created by import is owned by the person who ran the import; a record created by the web form has no creator and so no owner until routing gives it one).

### 1.2 Email and name clashes

- **An email already used by an active customer is refused**: "A customer with email 'x' already exists" (409). The database enforces the same thing as a backstop.
- **A name very similar to an existing one is a warning.** The check is a Jaro-Winkler similarity with a threshold of 0.92, so "Tau Mining Ltd" and "Tau Mining (Pty) Ltd" match and "Tau Mining" and "Tau Logistics" do not. The refusal text starts "A customer named 'X' already exists and looks very similar to 'Y'", which is what makes the screen show **Create anyway**. Do not reword the start of that message.
- **A web enquiry is never refused for a similar name.** The lead is created and a timeline note says "Possible duplicate of 'X'. Check the Duplicates screen and merge them if they are the same."
- **A web enquiry on a known email is attached, not created.** The existing customer gets a timeline note ("New enquiry through the web form from an existing customer. A follow-up may be needed.") and the owner is notified, or the account's admins if there is no owner.

### 1.3 Editing

- **The type cannot be changed by editing.** "The type cannot be changed by editing. Use Convert to customer instead" (or "Move back to lead"). Same type, or none sent, is fine.
- Concurrent edits: the second save is refused with "This record was updated by someone else, please reload and try again" (409).
- **Status** is `ACTIVE`, `INACTIVE` or `BLOCKED`. Setting the status it already has does nothing. A change writes a timeline entry.
- **Blocked** means no new quotes, invoices, recurring schedules or bookings: "'X' is blocked, so no new quotes, invoices or bookings can be created for them. Unblock the customer first." (409, code `CUSTOMER_BLOCKED`). It does not hide the customer or stop edits.
- **Inactive by silence.** Every night at 02:00 an `ACTIVE` record that is over 90 days old and has no booking (by booking date) and no invoice (other than draft or cancelled) in that time is set to `INACTIVE` by the system. Editing a record does not count as activity. The query has no type filter, so a lead that never trades is included.
- **Tags** are trimmed, lower-cased, inner spaces collapsed. Only letters, numbers, spaces and `- _ & + #` are allowed, at most 50 characters. A tag typed once is offered to everyone (`/customers/tags` lists them, most used first, up to 200).
- **Owner**: reassign to any user of the account, or clear it. Deal value and expected close date are updated separately.

### 1.4 Deleting and restoring

A delete hides the record (soft delete). It is **refused** while:

| Blocker | Message |
|---|---|
| Active bookings | "Cannot delete 'X' — 2 active bookings exist. Cancel or complete them first." |
| Branches under it | "Cannot delete 'X' — 1 branch sits under it. Move them to another company or make them top-level first." |
| Unpaid invoices | "Cannot delete 'X' — 1 unpaid invoice exist. Settle or void them first." |

All three are 409. Bulk delete (up to 200) says which records were refused and why. **Restore** needs the email to be free: "Cannot restore: another active customer already uses email 'x'. Update the email before restoring." An erased customer "cannot be restored".

Deleting a customer **only hides it**. It does not remove personal data. See section 16.

### 1.5 The list and the pipeline board

- The list is searched across name, email, phone and VAT number, and can be narrowed by type, status, owner, no owner, source and tag.
- "Mine" shows records owned by the person **or by nobody**.
- "Select everything that matches" collects at most **2,000** ids.
- The pipeline board shows every open lead up to **1,000** (newest first) and the latest **200** closed leads from the last **90 days**.

## 2. The lead pipeline

**Classes:** `Customer.changeStage`, `Customer.convertToCustomer`, `Customer.undoConversion`, `ConversionRules`.

Stages: `NEW`, `CONTACTED`, `QUALIFIED`, `WON`, `LOST`. Only a **lead** has a stage; setting a stage on a customer is refused ("Cannot set a pipeline stage on a non-lead customer"). A lead can be moved to any stage, with these exceptions:

| Move | Rule |
|---|---|
| Same stage | Nothing happens (no timeline entry, no workflow, no webhook) |
| WON to LOST, LOST to WON | Refused: "Reopen the lead before closing it as lost" (or won). Move it to an open stage first |
| To LOST | A reason is required: "Choose why the lead was lost". Reasons: `PRICE`, `COMPETITOR`, `NO_RESPONSE`, `NO_BUDGET`, `NOT_A_FIT`, `TIMING`, `OTHER`. With `OTHER` a note is required ("Add a note saying why the lead was lost"). The note is at most 500 characters |
| Away from LOST | The reason and note are cleared |

A bulk "set stage" to LOST also needs a reason ("Say why they were lost").

**Convert.** "Only a won lead can be converted to a customer." The same record becomes a `CUSTOMER`; the timeline, deal and tags carry over. The webhook `LEAD_CONVERTED` is sent and the audit log records it.

**Convert and an existing customer (0968).** Before a lead becomes a customer the server compares it with the other active customers (not other leads): the same VAT number, the same phone number (last nine digits), the same name (ignoring Pty, Ltd, CC and the like) or a very similar name. A pair a person dismissed on the Duplicates screen is not a match. If there is a match the conversion is refused with "This lead looks like an existing customer: 'X'" until a written reason (at most 500 characters) is sent; the reason goes to the audit log with the name it matched. With no match nothing changes and any reason sent is ignored. Up to five matches are listed, strongest first. Nothing is merged for the person: they can open the customer or combine the two on the Duplicates screen. The email needs no check because it is already unique across active records. `GET /customers/{id}/convert-check` lists the matches without changing anything.

**Undo a conversion.** The record becomes a lead again, still at WON, with its timeline and deal. An optional reason (at most 500 characters) is stored. It is **refused** if the customer has active bookings or unpaid invoices ("Cannot undo the conversion of 'X': 2 active bookings exist. Cancel or complete them first."), because a customer who has started to trade is no longer a lead.

A stage change that really changed the stage fires the `STAGE_CHANGED` workflows and webhook.

## 3. Opportunities

**Classes:** `OpportunityService`, `OpportunityRules`, `Opportunity`, `OpportunityStage`.

An opportunity is one deal. A company can have many, each with its own stage. This is separate from the single deal value on a lead.

| Rule | Detail |
|---|---|
| Created | For a company, in stage `PROSPECTING`. "Choose the company" if none |
| Name | Required, at most 255 characters |
| Amount | Not negative; at most 9,999,999,999,999.99; two decimals (half-up). No amount is stored as 0.00 |
| Notes | At most 4,000 characters |
| Lost note | At most 500 characters |
| Owner | Must be a user of the account: "That person is not a user of this account" |
| Stages and chance | `PROSPECTING` 10%, `QUALIFIED` 25%, `PROPOSAL` 50%, `NEGOTIATION` 75%, `WON` 100%, `LOST` 0% |
| Moves | Same stage refused ("It is already won"). WON to LOST and LOST to WON refused ("Reopen the opportunity before closing it as lost"). To LOST needs a reason, and `OTHER` needs a note |
| Weighted value | Amount times chance, **for open opportunities only** (`PROSPECTING` to `NEGOTIATION`); won and lost count 0 |
| Overdue | Open and the expected close date is before today |
| Summary | Open count and value, weighted value, overdue count, won count and value, lost count, and a row per stage |
| Concurrent edit | Refused with a conflict (version column) |

**Side effects.** Create: audit entry and webhook `OPPORTUNITY_CREATED` (payload is the opportunity). Move to WON: the `OPPORTUNITY_WON` workflows fire and the webhook `OPPORTUNITY_WON` is sent. Move to LOST: webhook `OPPORTUNITY_LOST`. Every stage change and delete is audited.

> **Payload note.** `OPPORTUNITY_WON` carries the **customer's** fields (the same shape as a lead event), while `OPPORTUNITY_CREATED` and `OPPORTUNITY_LOST` carry the **opportunity's**. A receiver must handle both shapes. See [15](15-INTEGRATIONS-GUIDE.md#what-a-message-looks-like).

## 4. Contacts, communications and follow-ups

**Classes:** `ContactService`, `CustomerCommunicationService`, `CustomerFollowUpService`, `CrmTaskService`, `CustomerFollowUpReminderScheduler`, `CrmTaskEscalationScheduler`.

### 4.1 Contacts

- The first contact on a customer becomes the **main contact** automatically. Adding a contact marked main makes the others not main.
- A customer **cannot be left with no main contact by editing**: "Make another contact the main contact first".
- **Removing** the main contact promotes the earliest-added remaining contact.
- An email is unique among a customer's active contacts: "This customer already has a contact with that email".
- Contacts are soft-deleted.

### 4.2 Communications

A log of calls, emails, meetings, WhatsApp, SMS and other, each `INBOUND` or `OUTBOUND`. Other modules add automatic entries (a quote or invoice emailed) through `CrmFacade.logCommunication`, which never throws to its caller. A logged communication can be **deleted** (hard delete) if logged in error. Erasure deletes them all.

### 4.3 Follow-ups and tasks

A follow-up is a task on a customer: due date, note, assignee, priority `LOW`, `NORMAL` or `HIGH`.

- **Completing needs an outcome**: `COMPLETED`, `NO_RESPONSE` or `RESCHEDULED`.
- **`RESCHEDULED` needs a new due date** ("A new due date is required when rescheduling") and creates a **new** follow-up linked back to the old one, with the same note and assignee. The old one stays completed. A chain of attempts is kept; one row is never silently re-dated.
- **Reopen** undoes a mistaken completion. **Delete** is a hard delete.
- **The task queue** lists open tasks across all customers (or the ones assigned to you), or those finished in the last 30 days. A finished task "cannot be changed. Reopen it first". A task can be reassigned (to a user of the account), snoozed (the new due date "cannot be in the past") or given a new priority.
- **Daily reminder (07:00).** Every open follow-up due today or earlier, with no reminder sent yet, is marked reminded, and each **assignee** receives one email listing theirs. *A follow-up with no assignee is marked reminded but nobody is emailed.* See [12](12-DECISIONS-AND-OPEN-ITEMS.md).
- **Escalation (07:30).** A task open and due three or more days ago, not escalated yet, is marked escalated and reported in one notification to the account's admins (type `CRM_TASK_ESCALATED`). If no admin can be found nothing is sent and nothing is marked.

## 5. Company groups

**Classes:** `CompanyHierarchyService`, `HierarchyRules`.

A company can sit under another company (`parent_customer_id`). A top company is level 1; a group can be at most **five levels** deep. Refusals:

- "A company cannot be its own parent".
- "That company is one of this company's own branches, so it cannot be its parent" (a loop).
- "A hierarchy can be at most 5 levels deep". The check counts the levels above the new parent plus the company and everything below it.

A company with branches cannot be deleted or erased until the branches are moved. The group screen shows the opportunities of the whole group.

## 6. Duplicates and merging

**Classes:** `DuplicateMatcher`, `CustomerDuplicateService`, `CustomerMergeService`, `MergeRules`.

### 6.1 Finding duplicates

Records are grouped when they share a **VAT number**, a **normalised phone number**, the **same name** (ignoring legal words such as Pty, Ltd, CC, Inc and Company), or a **very similar name** (the same 0.92 Jaro-Winkler test). Email is not a reason here because an active email can belong to only one customer. To avoid comparing every pair, the similar-name test runs only within groups of names (five or more letters) that start with the same two letters, and skips a group of more than 1,500. A pair someone marked "not duplicates" is remembered (`customer_duplicate_dismissals`) and no longer listed.

### 6.2 Merging

Merging needs `CUSTOMER_MERGE`. The record that is **kept** stays; the other is folded into it and soft-deleted.

| Rule | Detail |
|---|---|
| Two different records | "Choose two different customers" |
| Direction | "Keep the customer and merge the lead into it, not the other way round" (a customer cannot be merged into a lead) |
| Values | The kept record's values win; a blank is filled from the other; the person may choose the other's value for any field where both differ. Fields: name, email, phone, tax number, address, owner, source, deal value, expected close date, and each custom field |
| Phones are the same if the digits match; text is the same ignoring case | So a differing format is not shown as a conflict |
| Notes | Never lost: when both have notes and they differ, the other's are added under a heading |
| What moves | Contacts, follow-ups, communications, consent records, timeline, tags, opportunities, campaign places and branches |
| **What blocks it** | Any other table with a `customer_id` pointing at the removed record (invoices, bookings, quotes and so on) refuses the merge: "'X' has invoices (2) linked to it. Keep that record and merge the other one into it instead". Those records are not moved |
| Atomic | All in one transaction; a failure leaves both records untouched |
| Audit | The merge is logged (`MERGED`) |

The preview (`CUSTOMER_READ`) shows the differing fields, what would move and anything that blocks it, before anyone merges.

## 7. Import, export and bulk change

**Classes:** `CustomerImportService`, `ImportRowRules`, `ImportFile`, `CsvParser`, `XlsxRows`, `CustomerExportService`, `CsvRules`, `CustomerBulkService`, `BulkRules`.

### 7.1 Import

| Rule | Detail |
|---|---|
| Formats | CSV (comma, semicolon or tab separated) or the first sheet of an Excel `.xlsx` |
| Size | At most 5 MB and **2,000 rows** (rows after that are reported and not imported) |
| Header | The first row must be a header with a `name` column. Other columns read: `email`, `phone`, `taxnumber`, `notes`, `leadsource`, `customertype`, `tags`, `street`, `suburb`, `city`, `province`, `postalcode` |
| Row checks | The same as the add-customer form: name, email, phone, VAT number, notes length. An unknown lead source is reported with the allowed list |
| Duplicates | Three levels in order: exact email, normalised phone, similar name (0.92). A row that matches is **skipped and reported**, with its row number as it appears in the spreadsheet |
| Tags | Split on `;` or `\|`, at most 20 per row |
| Result | A job that runs in the background: status `PENDING`, `PROCESSING`, `DONE` or `FAILED`, with created, skipped and error counts and each row's error. The person who ran it receives a summary email |
| **What import does not do** | It creates records directly, so **imported leads are not routed, do not fire workflows or webhooks, send no new-lead notification, and write no audit line**. The records are owned by the person who ran the import. Type defaults to CUSTOMER unless the column says LEAD |

### 7.2 Export

- CSV with a byte-order mark so Excel reads names correctly, and rows ending in CRLF.
- **A cell that a spreadsheet would run as a formula is defused** with a leading apostrophe: a customer named `=HYPERLINK(...)` does nothing when finance opens the file. Cells starting `=`, `+`, `-`, `@`, tab or carriage return are treated this way.
- Needs `CUSTOMER_EXPORT` (the "export all including deleted" file accepts `CUSTOMER_EXPORT` **or** `CUSTOMER_DELETE`).
- A filtered export stops at **50,000** rows and says so. A segment export has the same cap.
- **Every export writes an audit line** (`EXPORTED`) saying which file and how many rows.

### 7.3 Bulk change

Up to **200** customers at a time: add or remove a tag, assign an owner, set a status, or set a stage. The request is checked before anything is touched ("Choose at least one customer", "Change at most 200 customers at a time", "Choose a tag", "Choose a status", "Choose a stage"). The answer says which records could not be changed and why; one refusal does not stop the others. A bulk delete is the same shape.

## 8. Custom fields

**Classes:** `CustomFieldService`, `CustomFieldRules`.

An account defines its own fields for customers. Eight kinds: `TEXT` (500 characters), `NUMBER` (at most 15 digits before the decimal point), `DATE` (`yyyy-mm-dd`), `CHOICE` (one of a list), `MULTI_CHOICE` (several), `YES_NO`, `EMAIL`, `URL`.

| Limit | Value |
|---|---|
| Fields per account | 30 |
| Label | 60 characters |
| Key | Made from the label ("Fleet size" becomes `fleet_size`), at most 40 characters, made unique with `_2`, `_3` |
| Options of a choice field | At least 2, at most 30, each at most 60 characters, no repeats ignoring case; a multi-choice option cannot contain `\|` |
| Email, URL | At most 254 and 500 characters |

Values are checked when a customer is saved: an unknown field is refused ("Unknown field 'x'"); a required field must be filled ("Fleet size is required"); a blank clears a field. **A field that has been switched off keeps its stored values** (kept, not shown), so turning it back on loses nothing. Defining and changing fields needs `CRM_ADMIN`.

## 9. Segments

**Classes:** `SegmentService`, `SegmentRules`, `SegmentPlan`, `SegmentPrefilter`.

A segment is a name and a list of conditions; **who is in it is worked out each time it is read**, not stored. A customer is in a segment when it meets **every** condition.

| Limit | Value |
|---|---|
| Segments per account | 50 |
| Conditions per segment | 10 |
| Name | 60 characters |
| "Within / older than days" | At most 3,650 |
| Members shown | The first 200, plus the total. The export has every member, up to 50,000 |

Conditions: type, status, source, stage, owner (each is / is not; owner may be `UNASSIGNED`), tag (has / does not have), deal value (greater / less than), created and updated (within / older than N days), email and phone (set / not set), and any custom field (`CF:key`), with the comparisons that fit its kind: text contains/is, number greater/less/equals, date before/after, choice is/is not, multi-choice has/does not have, yes/no is, and set/not set for all.

## 10. Lead capture

**Classes:** `LeadCaptureService`, `LeadCaptureRules`, `CaptureKey`.

| Rule | Detail |
|---|---|
| Authorisation | The header `X-Crm-Key`. Missing, unknown or revoked is 401 "A valid API key is required" |
| Keys | At most **10 active** keys per account ("Revoke one you no longer use"). A key looks like `hf_crm_` plus 43 URL-safe characters, is shown **once**, and only its SHA-256 hash and its first 12 characters are stored. The use time is recorded |
| Robot trap | A filled-in `website` field is treated as spam: the answer is `IGNORED` and nothing is created |
| Input | A name or a company is required ("Send a name"). Name or company at most 255; email valid; phone as above; message at most 2,000. Company is used as the record name when both are sent, and the person's name goes in the notes |
| Source | The sender's `source` if it is one of ours, otherwise the key's default (website if none) |
| Attribution | `utmSource`, `utmMedium`, `utmCampaign` and `pageUrl` are added to the notes. Each is cut to 100 characters (300 for the page), control characters are dropped, and the page is kept **only if it is a plain http or https address** |
| Consent | Recorded **only when `consent` is exactly true** and an email was left. A missing or false tick-box is never consent. The record is `CONSENT`, purpose `MARKETING`, source `WEB_FORM`. If recording it fails, the lead is still kept |
| Answers | `CREATED`, `ATTACHED` (known email, added to that customer), `DUPLICATE` (two enquiries on the same new email at the same moment), `IGNORED` (robot trap) |
| Module | "CRM is not active for this account" (403) when the account has no CRM module |
| Flow | Goes through the ordinary lead creation path, so routing, workflows, webhooks and the new-lead notification all apply |
| Rate limit | 60 requests per 60 seconds per client IP |

## 11. Scoring, routing and workflows

**Classes:** `LeadScoring`, `LeadRouting`, `WorkflowRules`, `LeadConditions`, and their services. Detail and examples in [16](16-AUTOMATION-GUIDE.md).

**Conditions** (shared by all three). A condition is a field, a comparison and a value, and is true or false for a lead. Fields: `SOURCE`, `STAGE`, `DEAL_VALUE`, `HAS_EMAIL`, `HAS_PHONE`, `HAS_OWNER`, `TAG`. Source, stage, the three has-fields and tag compare only with "is". Deal value compares with "at least" or "at most", must be a number and not negative; a lead with no deal value never matches a deal-value condition. The value is at most 100 characters. A rule with no condition applies to every lead (routing and workflows only).

**Scoring.**
- A rule has a name (120 characters), a condition and **points from -100 to 100, not zero**.
- A lead's score is the sum of the points of every rule it matches, **kept between 0 and 100**.
- Bands: **Hot** from 60, **Warm** from 30, **Cold** below 30.
- The reasons are listed with the score, for example "Website (+20)".

**Routing.**
- Rules are tried in order; **the first that matches wins**.
- A rule has 1 to **20** people, each once. They are handed leads **in turn** (a pointer moves on after each).
- A person who is no longer a user of the account is skipped; if nobody in the rule can take it, the next matching rule is tried.
- Routing acts only on a lead **nobody owns**. "Run routing" gives every open unowned lead to the first rule that fits.
- The pointer is moved under a row lock, so two leads arriving together cannot get the same person.

**Workflows.**
- At most **30** per account and **10** per trigger event.
- Triggers: `LEAD_CREATED`, `STAGE_CHANGED` (optionally for one stage only; a stage on any other trigger is refused), `OPPORTUNITY_WON`.
- One action each. `CREATE_TASK` (text up to 500, due in 0 to 365 days), `ADD_TAG` (up to 50), `ASSIGN_OWNER` (a user), `NOTIFY_OWNER` (a message up to 500).
- A workflow runs **after** the change commits, in its own transaction, and a failure is logged and does not undo the change. Each run is written to the workflow log with its outcome.

## 12. Campaigns and journeys

**Classes:** `CampaignService`, `CampaignRules`, `CrmJourneyScheduler`.

| Rule | Detail |
|---|---|
| Limits | 50 campaigns per account, 10 steps per journey, 2,000 people per campaign, 500 added at once |
| Name, goal | 120 and 500 characters. The end date cannot be before the start date |
| Status moves | `DRAFT` to `ACTIVE`; `ACTIVE` to `PAUSED` or `COMPLETED`; `PAUSED` to `ACTIVE` or `COMPLETED`. "A finished campaign cannot be started again" |
| Editing steps | Only while not running: "Pause the campaign before changing its steps"; a finished campaign cannot be changed |
| Steps | Day 0 to 365, never before the step above. Same four actions as workflows, with the same limits |
| People | Added by name or as everyone a segment matches now. Status `ADDED`, `CONTACTED`, `RESPONDED`, `CONVERTED`, set by hand |
| Journey run | Daily at 06:45. A step is due when the person's added date plus its day offset has come; the campaign must be active and today inside its dates. **Someone who has responded or converted, or whose lead is won or lost, leaves the journey** |
| Start | A draft with nobody in it cannot start: "Add people before starting the campaign" |
| Delete | Not while running: "Pause the campaign before deleting it" |
| Numbers | Response rate and conversion rate are whole percentages of everyone added, or empty while nobody has been added |

## 13. Webhooks

**Classes:** `WebhookService`, `WebhookRules`, `WebhookOutbox`, `WebhookDispatcher`, `WebhookSender`, `CrmOutboxRules`, `WebhookMessageService`. Full description in [15](15-INTEGRATIONS-GUIDE.md#webhooks).

- At most **10** webhooks per account. Name up to 120 characters. At least one event; `PING` is not selectable (only the test button uses it).
- The address must be **https**, at most 500 characters, with **no user name or password**, and **not point inside a network**: `localhost`, `.local`, `.internal`, `.lan`, a name with no dot, or an IP in a private, loopback, link-local, carrier-grade NAT, multicast, unspecified or unique-local range. The address is checked again when sending, on the resolved IP.
- Messages are **signed**, the receiver has **5 seconds**, **redirects are not followed**, and the call is made to the IP that was checked.
- A message is tried **3 times**: after attempt 1 wait 30 seconds, after attempt 2 wait 5 minutes. Only a busy, down or slow receiver (408, 425, 429, 5xx, no answer) is retried; a refusal, redirect or blocked address is given up at once.
- **Ten failures in a row suspend the webhook** and the audit log says so. Saving the webhook clears the suspension. A test, or an attempt that will be retried, does not count toward the ten.
- Only a **given-up** message can be sent again by hand, with a fresh set of attempts and the same delivery id.
- The signing secret is shown **once**, stored encrypted, and replaced by "rotate", after which the old one stops working at once.

## 14. Audit log

**Classes:** `CrmAuditService`, `AuditRules`, `AuditCsvRules`, `CrmAuditExportService`.

Recorded for: customers, opportunities, company groups, scoring and routing rules, workflows, report schedules, integrations (keys and webhooks), campaigns, journeys, custom fields and segments. Actions: created, updated, deleted, stage changed, converted, conversion undone, merged, parent changed, reordered, run, sent, key created, key revoked, started, stopped, exported.

- Each line has the record type, id, name (at most 200 characters), the action, a detail (at most 500) and who did it.
- **Writing the audit line never stops the action.** A failure to write is swallowed (it is logged), so a change can in rare cases exist without its line.
- Search is newest first with a page size of 50, at most 100. "The start date cannot be after the end date". The CSV export is capped at 20,000 lines.
- Erasing a customer removes its name and detail from its audit lines but keeps the lines.
- There is no purge.

## 15. Reports and targets

**Classes:** `CrmReportingService`, `ReportRules`, `ReportScheduleService`, `ReportDigest`, `SalesTargetService`, `TargetProgress`.

- **Funnel**: how many leads reached each stage, stage-to-stage conversion, and average time in stage. **Sources**: leads, wins and win rate per lead source. **Lost reasons**: lost leads grouped by reason with count and deal value.
- **Scheduled reports**: three kinds, `PIPELINE`, `SOURCES`, `FUNNEL`; `WEEKLY` (sent on **Monday**) or `MONTHLY` (sent on the **1st**). At most 20 schedules per account and 20 recipients each, each listed once. **No recipients means the account's admins.** A schedule is never sent twice in one day. The job runs at 06:15.
- **Targets**: one target per salesperson per month, period `YYYY-MM`; setting it again replaces it. The person must be a user of the account. Progress counts a deal **in the month it was marked won**, in the account's time zone, credited to its owner; a win with no owner is not counted. Rows are ordered most achieved first; the percentage is empty when there is no target.

## 16. Consent, retention, export and erasure

The rules for these are written once, in [09](09-COMPLIANCE-AND-DATA-PROTECTION.md). In short: consent is a record per purpose with a lawful basis, source and evidence; the default retention is **7 years**; a nightly job **flags** expired retention and never deletes; the data-subject export needs `POPIA_EXPORT`; erasure needs `POPIA_ERASE`, the customer's name typed in (case and surrounding spaces do not matter), and no active bookings, branches or unpaid invoices, and cannot be undone.

---

## Limits at a glance

| What | Limit |
|---|---|
| Name (customer, opportunity) | 255 characters |
| Customer notes | 5,000 characters |
| Tags per customer on creation | 20, each 50 characters |
| Customers in one bulk change | 200 |
| "Select all that match" | 2,000 |
| Pipeline board | 1,000 open and 200 closed in the last 90 days |
| Import | 5 MB, 2,000 rows |
| Export (filtered, segment) | 50,000 rows |
| Audit CSV | 20,000 lines |
| Custom fields per account | 30 |
| Segments per account / conditions | 50 / 10 |
| Workflows per account / per event | 30 / 10 |
| Routing assignees per rule | 20 |
| Campaigns / steps / people / added at once | 50 / 10 / 2,000 / 500 |
| Webhooks per account | 10 |
| Active capture keys | 10 |
| Report schedules / recipients | 20 / 20 |
| Company hierarchy depth | 5 levels |
| Webhook attempts | 3 (30 seconds, then 5 minutes) |
| Webhook receiver time-out | 5 seconds |
| Webhook failures before suspension | 10 in a row |
| Webhook log and finished outbox kept | 30 days |
| Inactivity | 90 days |
| Task escalation | 3 days late |
| Default consent retention | 7 years |
| Lead capture | 60 requests per 60 seconds per IP |
| Import queue | 2 to 4 threads, queue of 20 |

## Refusals and their codes

The module's services throw plain exceptions that the shared handler turns into HTTP statuses. Most refusals carry only a message; only a few carry a code.

| Exception | HTTP | Typical cause |
|---|---|---|
| `IllegalArgumentException` | 400 | A value is missing, too long, malformed or not allowed ("Choose why the lead was lost") |
| Bean validation | 400 | The request body failed `@Valid`; the answer lists the fields |
| `ResourceNotFoundException` | 404 | The record does not exist, is deleted, or belongs to another account |
| `ConflictException` | 409 | A rule about the record's state or a clash ("A customer with email 'x' already exists", delete blockers, merge blockers, erase blockers) |
| `IllegalStateException` | 409 | An entity refused the move ("Reopen the lead before closing it as lost") |
| Optimistic lock | 409 | "This record was updated by someone else, please reload and try again" |
| Row lock timeout | 409 or retry | A row another request is still changing; safe to retry |
| `ResponseStatusException` | as set | Lead capture: 401 for a bad key, 403 when CRM is not active |
| `HandyFlowException` with a code | as set | `CUSTOMER_BLOCKED` (409), thrown by `CustomerGate` |

One message is also a **signal to the screen**: the similar-name refusal starts with "A customer named '" and contains "very similar"; the web app shows **Create anyway** when it sees that. `DuplicateRules.isSimilarWarning` is the single test for it.
