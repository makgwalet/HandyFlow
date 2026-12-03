# CRM: glossary

Words as this module uses them. Where a screen and the code use different words, both are given.

| Term | Meaning |
|---|---|
| **Account** | One business using HandyFlow. The code calls it a *tenant*. Every CRM record belongs to exactly one account and is never visible to another |
| **Active customer** | A customer that is not deleted. Status can be Active, Inactive or Blocked |
| **Activity** | A line on a customer's timeline made by the system when something changes (stage moved, owner changed). Not the same as a *communication* |
| **Anonymised** | A customer whose personal details were wiped by erasure. The record remains as a number and cannot be restored |
| **Audit log** | The CRM's record of sensitive actions: who, what, when. Readable with `CRM_AUDIT_READ` |
| **Blocked** | A customer status that stops new bookings and invoices (`CUSTOMER_BLOCKED`, HTTP 409). Set by hand |
| **Branch** | A company belonging to a parent company in a group. Up to 5 levels |
| **Campaign** | A group of people worked through a journey of internal steps. Not a mass email |
| **Capture key** | A secret that lets a website form or system send leads in. Starts `hf_crm_`. Shown once |
| **Communication** | A call, meeting, email or note a person logged on a customer. Appears on the timeline |
| **Consent** | A record that a person agreed to something (a purpose), with a lawful basis, source and dates. Withdrawn, not deleted |
| **Contact** | A person at a customer company |
| **Convert** | Turn a lead into a customer. Can be undone |
| **Custom field** | A field the account adds to customers: text, number, date, choice, yes/no, multi-choice, email or URL. Up to 30 |
| **Customer** | A record of a person or company the business deals with. Leads and customers are the same table; *type* tells them apart |
| **Delivery id** | The id of a webhook message, in `X-HandyFlow-Delivery`. Same on every retry |
| **Duplicate** | Two customers that look like the same one: same VAT number, same phone, same name, or a very similar name |
| **Erase** | Irreversibly remove a person's personal data (POPIA). Needs `POPIA_ERASE` |
| **Escalation** | A task overdue for too long is passed up and a digest is sent |
| **Facade** | The small set of methods other modules may call on the CRM (`CrmFacade`) |
| **Follow-up** | A dated to-do on a customer. The task queue is all follow-ups |
| **Funnel** | Report of how many leads reach each stage |
| **Gate** | `CustomerGate`: the check Bookings and Invoicing make so a blocked customer cannot be billed |
| **Hot / Warm / Cold** | Lead score bands: 60 or more, 30 or more, below 30 |
| **Journey** | The ordered steps of a campaign, each with a day offset |
| **Lawful basis** | The POPIA ground for processing: one of six values on a consent record |
| **Lead** | A customer record of type Lead: a prospect not yet won |
| **Lead source** | Where a lead came from: Website, Referral, Walk-in, Phone, Email, Social media, Advert, Event, Partner, Other |
| **Lease** | A database lock that lets only one server run a scheduled job. In `scheduler_locks` |
| **Lost reason** | Why a lead or deal was lost: Price, Competitor, No response, No budget, Not a fit, Timing, Other |
| **Merge** | Combine two customers into one. Moves contacts, follow-ups, communications, consent, timeline, tags, opportunities and branches. Refused if other modules still point at the one being removed |
| **Mine** | A filter showing records you own **or nobody owns**. Not a restriction |
| **Module guard** | The check that refuses CRM calls for an account without the CRM |
| **Opportunity** | One deal with a customer, with its own stage and value. A customer can have many |
| **Outbox** | The saved queue of webhook messages waiting to be sent. States: Pending, Retry, Delivered, Dead |
| **Owner** | The user responsible for a customer, lead or deal |
| **Permission** | A named right such as `CUSTOMER_READ`. Twelve belong to the CRM |
| **Pipeline** | The stages a lead moves through: New, Contacted, Qualified, Won, Lost |
| **POPIA** | South Africa's Protection of Personal Information Act |
| **Retention date** | When a record's kept-for period ends. The nightly job flags it; nothing deletes it |
| **Rotate** | Replace a webhook's secret. The old one stops at once |
| **Routing** | Handing new unowned leads to people by rule, in turn |
| **Rule class** | A small class with no database access that holds one decision (`*Rules`) |
| **Saved view** | A remembered set of filters on the customer list. Kept in the browser |
| **Score** | A lead's 0 to 100 rating from scoring rules |
| **Segment** | A saved list of conditions. Members are worked out each time it is read |
| **Soft delete** | Marking a record deleted without removing the row. Customers can be restored |
| **Stage** | A position in the lead pipeline, or in an opportunity: Prospecting, Qualified, Proposal, Negotiation, Won, Lost |
| **Suspended** | A webhook switched off automatically after ten failures in a row |
| **Target** | A salesperson's won-deal goal for a month |
| **Tenant** | The code's word for an account |
| **Trap field** | The hidden `website` field on the capture form; if filled, the lead is ignored |
| **Webhook** | An address HandyFlow calls when something changes, with a signed message |
| **Workflow** | "When this happens, do this one thing": create a task, add a tag, assign an owner or notify the owner |
