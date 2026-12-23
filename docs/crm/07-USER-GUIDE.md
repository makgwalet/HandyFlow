# CRM: user guide

A task-by-task guide for the people who use the CRM every day. It says what to click, what the screen will refuse and why, and where to go when something looks wrong. Rules and limits behind each task are in [06](06-BUSINESS-RULES.md); this guide links to them instead of repeating them.

**What you see depends on your permissions.** If a section or button below is missing for you, you probably do not hold the permission it needs; the permission is named in each task. Ask your administrator. See [05](05-PERMISSIONS-AND-ACCESS.md).

## Finding your way

Open **Customers** in the main menu. The CRM has its own menu with six groups.

| Group | Sections | For |
|---|---|---|
| Overview | Dashboard, Tasks | Where to start the day |
| Customers | Customers, Company groups, Segments, Duplicates | The records themselves |
| Sales | Pipeline, Opportunities, Campaigns | Moving deals forward |
| Insight | Funnel report, Forecast, Team, Scheduled reports | Reading how sales is going |
| Automation | Scoring & routing, Automation | Rules that act on new leads |
| Setup | Custom fields, Integrations, Audit log | Administration. Integrations and Audit log show only to people with the permission |

Opening a customer takes you to its own page with seven tabs: **Overview, Contacts, Opportunities, Group, Follow-ups, Communications, Consent**. The tab is in the address bar, so you can send a colleague a link to the exact tab.

## Start of the day

1. **Dashboard** shows the funnel, where leads come from, and what needs attention. "Nothing is late" means no overdue follow-ups.
2. **Tasks** lists open follow-ups across all customers. Use **My tasks** or **Everyone's tasks**, filter by priority, and search. A task marked **ESCALATED** has been three or more days late and the account's admins have been told. You can reassign a task, snooze it to a later date (not a date in the past), change its priority, or reopen a finished one. **Export CSV** downloads the list.

## Add a customer or lead

*Needs `CUSTOMER_CREATE`.*

1. In **Customers**, choose **Add Customer**.
2. Fill in the **name** (the only required field), and the email, phone, address, VAT number and notes you have. Choose whether this is a **lead** or a **customer**. If you do not choose, it is a customer.
3. Choose **Create Customer**. You become its owner.

What the screen may tell you:

| Message | What it means | What to do |
|---|---|---|
| "A customer with email '…' already exists" | Two customers cannot share an email | Open the existing one. If it is the same company, add your information there |
| "…looks very similar to '…'" with a **Create anyway** button | The name is close to an existing one | Check the existing record. If this is a different company or branch, choose **Create anyway**. If it is the same one, open that record instead |
| "Phone must start with + or 0…" | The number must start with `+` or `0` and have 7 to 20 digits, spaces or hyphens | Correct it |
| "SA VAT number must be exactly 10 digits" | | Correct it |

## The Leads screen

**Leads** is the first item under Customers in the sidebar. It is the Customers list fixed to leads: the same search, filters, sorting, saved views, bulk actions and export, without the type filter, and **Add Lead** starts a new record as a lead. A lead is still the same record that becomes the customer when it is converted, so nothing is copied. Customers still shows both.

## Work a lead through the pipeline

*Needs `CUSTOMER_UPDATE`.* Open **Pipeline** for the board: one column for each stage, **New, Contacted, Qualified, Won, Lost**.

- **Move a lead** by dragging its card, or with the stage selector on its record.
- **Lost**: you must choose a reason (price, competitor, no response, no budget, not a fit, timing, other). With **other**, add a note. Choose **Mark lost**.
- **Won to Lost, or Lost to Won, is not allowed in one move**: "Reopen the lead first". Move it back to an open stage, then on.
- **Edit deal** sets the deal value and expected close date.
- **Assign to me** and **Unassign** change the owner. The owner filter offers all owners, **Mine**, or **Unassigned**.
- **Convert to customer** appears on a **Won** lead. The same record becomes a customer; nothing is copied or lost.
- **Undo conversion** turns a customer back into a lead, but only while it has **no active bookings and no unpaid invoices**. Give a reason if you can.

The board shows every open lead and the closed ones from the last 90 days.

## Keep the record up to date

Each action below is on the customer's page and needs `CUSTOMER_UPDATE`.

| To | Do |
|---|---|
| Add a person | **Contacts** tab. The first contact becomes the main contact. To change who is main, mark another contact as main; you cannot simply un-mark the main one |
| Log a call or email | **Communications** tab: choose Call, Email, Meeting, WhatsApp, SMS or Other, the direction, and a summary. Delete an entry if you logged it by mistake |
| Remember to chase | **Follow-ups** tab: due date, note, who it is for. When it is done, **Record outcome**: Completed, No response, or Rescheduled. Rescheduling asks for the new date and makes a **new** follow-up, leaving the old one in the history |
| Leave a note | Add a note on the customer. A note records who wrote it and when, and appears on the timeline |
| Tag | Add tags on the record. Tags are lower case; one typed once is offered to everyone |
| Record a deal | **Opportunities** tab. See below |
| See bookings, quotes and invoices | **Overview** tab, the Customer 360 summary. It is read-only |
| Print a profile | Download the customer profile as a PDF |

**Block a customer** by setting its status to **Blocked**. Quotes, invoices, recurring schedules and bookings cannot then be created for them until you unblock. The record is still visible and editable.

**Inactive.** A record with no bookings and no invoices for 90 days is set to **Inactive** automatically in the night. This is a label; nothing is deleted. Set it back to Active if it is wrong.

## Opportunities

An opportunity is one deal with a company. A company can have several, each with its own stage and amount, which a single lead's deal value cannot show.

1. Open the company's **Opportunities** tab (or the **Opportunities** section for all of them), and add one with a name, amount, expected close date and owner.
2. Move it through **Prospecting, Qualified, Proposal, Negotiation, Won, Lost**. Each open stage carries a chance (10, 25, 50, 75 per cent) used for the **weighted** forecast.
3. Closing as **Lost** needs a reason, and "other" needs a note. Won and Lost are final until you move the opportunity back to an open stage.
4. The **Forecast** section totals the open pipeline, the weighted value, what is overdue, and wins.

## Find and clean up customers

- **Search** looks across name, email, phone and VAT number. Narrow by type, status, owner, source or tag.
- **Saved views** keeps a search and filter set under a name. *Saved views are stored in your browser for your login. They do not follow you to another browser or computer, and clearing the browser's data removes them.*
- **Select several** with the tick boxes, or select everything the list shows (up to 2,000), to use the **bulk bar**: add or remove a tag, set the owner, set the status, move leads to a stage, or add them to a campaign. Blocking and deleting ask you to confirm. The bar tells you which records could not be changed and why; the rest are changed.
- **Duplicates** lists records that look like the same business (same VAT number, same phone, same name, or a very similar name). For each group choose **Merge**, or mark them as not duplicates and they will not be listed again.
- **Merge** (needs `CUSTOMER_MERGE`) shows the fields that differ and lets you choose which value to keep. The record you keep stays; the other is removed. **If the record being removed has invoices, bookings or quotes, the merge is refused** and tells you to keep that one instead.
- **Deleted** tab: customers you deleted are restorable here (needs `CUSTOMER_DELETE`). A deleted customer's email is free to use again; restoring one whose email has since been taken is refused until you change the email.

## Delete a customer

*Needs `CUSTOMER_DELETE`.* A delete only **hides** the customer; it does not remove their personal data (see Erase below). It is refused while the customer has **active bookings**, **branches** under it, or **unpaid invoices**, and says which.

## Import customers

*Needs `CUSTOMER_CREATE`.*

1. Choose **Import Customers** and drop in a **CSV** (comma, semicolon or tab separated) or an **Excel `.xlsx`** file. Up to 5 MB and 2,000 rows.
2. The first row must be a header with at least a **name** column. Other columns it understands: email, phone, taxnumber, notes, leadsource, customertype, tags, street, suburb, city, province, postalcode.
3. Wait for the result: **Imported**, **Skipped**, **Total rows**, and a list of skipped rows with the **reason skipped** (a bad email, a duplicate email, a duplicate phone, a name very like an existing one, an unknown lead source).
4. You also receive an email when it finishes.

Two things to know: imported people are **owned by you**, and **imported leads are not routed to anyone and do not start workflows**. If you need leads handed out after an import, use **Scoring & routing** and run routing from there (it gives every open lead with no owner to the first rule that fits).

## Export customers

*Needs `CUSTOMER_EXPORT`.* The export button offers **Active customers (CSV)**, **What the list shows (CSV)** (your current search and filters, up to 50,000 rows) and **All customers incl. deleted**. Opens correctly in Excel. Every export is written to the audit log with its row count. Handle the file as you would the customer list itself.

## Segments and campaigns

- **Segments** (needs `CUSTOMER_UPDATE` to change): a saved list defined by conditions such as "source is website, tag has vip, no email". Who is in it is worked out each time you open it. **Preview** shows who would match before you save.
- **Campaigns**: create one, add people (by name, or everyone a segment matches), build the **journey** (timed steps such as "day 3: create a task to call"), then **start** it. A journey step creates a task, adds a tag, assigns an owner or notifies the owner. **It does not send anything to the customer.** Mark people **Contacted**, **Responded** or **Converted** as they move; a person who responds or converts stops receiving steps. Pause a campaign before changing its steps.

Details and worked examples are in [16](16-AUTOMATION-GUIDE.md).

## Reports

- **Funnel report**: how many leads reached each stage, and how long they stay.
- **Dashboard**: the funnel, where leads come from, and what needs attention.
- **Team**: each salesperson's wins against their monthly target. Setting targets needs `CRM_TARGETS_MANAGE`.
- **Scheduled reports**: pick a report (pipeline, lead sources or funnel), weekly (Mondays) or monthly (the 1st), and who gets it. If you name nobody, the account's admins receive it. Use **Send now** to send straight away.

## For administrators

| Task | Where | Permission |
|---|---|---|
| Add fields of your own (text, number, date, choice, several choices, yes or no, email, web address) | Setup > **Custom fields** | `CRM_ADMIN` |
| Score leads (points when a lead fits), and hand new leads to people in turn | **Scoring & routing** | `CRM_ADMIN` |
| "When X happens, do Y" | **Automation** | `CRM_ADMIN` |
| Put a form on your website; send events to other systems | Setup > **Integrations** | `CRM_INTEGRATIONS` |
| See who changed what | Setup > **Audit log** | `CRM_AUDIT_READ` |

How to connect a website form and a webhook, step by step, is in [15](15-INTEGRATIONS-GUIDE.md).

## Privacy tasks

- **Consent** tab: record what a customer agreed to, with the lawful basis, the purposes and the source, and withdraw it if they change their mind. Review a consent record when its retention date comes up.
- **POPIA export** (needs `POPIA_EXPORT`): downloads everything held about a customer, as data or as a PDF, for a data-subject request.
- **Erase permanently** (needs `POPIA_ERASE`): wipes the customer's personal details. **It cannot be undone and the customer cannot be restored.** You must type the customer's name to confirm, and it is refused while the customer has active bookings, branches or unpaid invoices. Invoices and bookings keep pointing at the record, which is now called "Erased customer".

The reasoning and the legal background are in [09](09-COMPLIANCE-AND-DATA-PROTECTION.md).

## When something looks wrong

| You see | Likely reason | Do |
|---|---|---|
| A section is missing from the menu | You lack the permission, or your account does not have the CRM module | Ask an administrator |
| "This record was updated by someone else, please reload and try again" | Someone saved before you | Reload the record and make your change again |
| A lead you expected to be assigned has no owner | It came from an import, or no routing rule matched, or the people in the matching rule are no longer users | Use **Run routing**, or assign it |
| A follow-up reminder email did not come | The follow-up has no assignee, or your user has no email on file | Assign it. See [12](12-DECISIONS-AND-OPEN-ITEMS.md) |
| A customer vanished from the list | Deleted, or **Inactive**, or hidden by a filter or a saved view | Check **Deleted**, the status filter and the active view |
| A webhook stopped sending | Ten failures in a row suspend it | Fix the receiver, then open the webhook and save it again |
| An import skipped rows | Each skipped row has a reason in the result | Fix the file and import only those rows |

## Walk-through checklist

To prove the module works end to end after a deployment or an upgrade, follow [`tests/CRM-TEST-DATA-PACK.md`](../../tests/CRM-TEST-DATA-PACK.md). It lists test data to enter through the screens in sections A to K (customers, pipeline, opportunities, segments, custom fields, scoring and routing, automation and others), with the dates assuming a Wednesday, 21 October 2026. A short version:

1. Add a lead; add a second with a similar name and use **Create anyway**.
2. Move the lead to Qualified, then Lost with a reason; reopen it; move it to Won; convert it.
3. Add a contact, a follow-up, a communication and a note; check the timeline shows each.
4. Add an opportunity and move it through the stages.
5. Make two duplicates and merge them.
6. Import a small file with one good row, one bad email and one duplicate; read the result.
7. Make a segment, preview it, save it.
8. Create a lead capture key and send a lead with it; confirm it appears.
9. Record consent and withdraw it.
10. Delete a customer and restore it.
