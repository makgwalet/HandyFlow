# Creative: product overview

## 1. Purpose

Creative runs the work of a creative studio, agency or in-house creative team from first enquiry to final invoice: design, branding, photography, video, copy and similar. It keeps one record per piece of work (a **job**) and everything around it: the brief, the plan, time and cost, versions of the work, the client's approval, delivery, and the money.

It started as a small proofing-and-approval tool (a client approves a proof from an emailed link). Patches 0245 to 0268 built the rest. Section 3 lists what exists.

## 2. Who uses it

| Person | What they do in Creative |
|---|---|
| Producer / project manager | Creates jobs, plans work, uploads proofs, delivers files |
| Client-service / account manager | Captures enquiries and briefs, sends proofs to the client, handles scope changes, gives the client a status page |
| Creative staff | Log hours against tasks and jobs |
| Finance | Quotes and invoices jobs, sets rates, records other costs and freelancer cost, bills retainers, reads margins and reports |
| Company administrator | Chooses who holds which role |
| Client (no login) | Approves proofs, asks for changes, downloads deliveries, watches progress on a status page, all from secret links |
| Freelancer | Not a user. Recorded on a job so their cost is tracked |

## 3. Capabilities

| Area | What it does | Section of user guide |
|---|---|---|
| Enquiries | Capture a prospective job, convert it to a job or mark it lost | 2 |
| Jobs | Title, client (linked to CRM), type, dates, budget, status, assignee | 3 |
| Structured brief | Objectives, audience, key message, tone, deliverables, references, constraints, approver; completeness shown | 3 |
| Quote and invoice | Draft quote in Invoicing from the job, draft invoice (deposit or balance) from the accepted quote | 8 |
| Work plan | Milestones and tasks with assignee, due date, estimate; progress | 4 |
| Job templates | Save a plan as a template; add a template's tasks to a job | 4 |
| Workload | People against weeks, estimated hours, over-capacity flag | 4 |
| Time and cost | Hours per person with a rate, other costs, margin and budget used | 5 |
| Freelancers | Cost tracking per job: agreed rate, entries, approval, supporting documents | 10 |
| Proofs | Numbered versions, pin comments on images, timecode comments on video, compare versions | 6 |
| Client approval | Single, sequential or parallel approvers through the shared approvals engine; certificate PDF | 6 |
| Revisions and scope changes | Numbered rounds against an allowance; extra work with extra price, approved or declined | 7 |
| Assets | Library with immutable numbered versions, tags, search | 9 |
| Delivery | Packages of final files with an expiring client download link | 9 |
| Client page | A per-job status page for the client, read-only by default | 11 |
| Retainers | Monthly fee, included hours, overage rate, draft invoice per month | 12 |
| Reports | Overview, profitability by client, type or job, CSV export | 13 |
| Roles | Three editable starting roles; granular permissions | Admin guide |
| Notifications | Daily reminders for unapproved proofs and overdue jobs | Runbook |
| Audit | Every staff action and client link use is logged | Security |

## 4. How a job moves

```
BRIEFING --START--> IN_PROGRESS --SEND--> AWAITING_APPROVAL --APPROVE--> APPROVED --DELIVER--> DELIVERED
   ^                    ^                       |                          |                       |
   |                    +-------START-----------+--REVISE--> IN_REVISION <--+--REVISE              | all work invoiced
   +-----------START-----------------------------------------------+                              v
                                                                                                INVOICED
CANCEL is allowed from any live status (everything before DELIVERED) and ends in CANCELLED.
```

DELIVERED, INVOICED and CANCELLED accept no further actions. Rules and error codes: [Business rules](CREATIVE-BUSINESS-RULES.md), section 1.

Typical path: enquiry → convert to job → brief → quote (accepted in Invoicing) → plan and time → upload proof → client approves → deliver → invoice.

## 5. How it fits the other modules

| Module | What Creative uses it for | Direction |
|---|---|---|
| Invoicing | Draft quotes, quote status, invoices from an accepted quote, retainer invoices | Creative calls it through `InvoicingFacade` |
| CRM | Customer link, customer search | Creative reads customers |
| Billing | Company VAT settings for retainer invoices | Creative reads |
| Approvals | Client approval of a proof (single, sequential, parallel), tokens, evidence | Creative creates requests and listens |
| Audit trail | Records staff and client actions | Creative writes |
| Shared file storage | Stores all files (proofs, deliverables, assets, freelancer documents) | Creative writes and reads |
| Identity | Users, roles, permissions, role templates | Creative checks authorities; role screens live in Settings |
| Tasks, Projects, Contracting | Not used. Creative owns its small plan model on purpose | none |

Creative may depend only on the modules named in its Spring Modulith declaration (`shared`, `approvals`, `audittrail`, `invoicing`, `crm`, `billing`).

## 6. Money conventions

- Every amount in Creative excludes VAT. VAT is decided by Invoicing from the company's VAT status.
- Rand is the only currency in reports. A freelancer can be agreed in another currency with a typed exchange rate; reports show rand.
- Revenue for margin purposes is the quote plus approved scope changes, not what was invoiced or paid.

## 7. What Creative deliberately does not do

- No artificial intelligence features. They were deferred by decision (2 December): no client data goes to an AI provider, and the app is structured so a controlled integration can be added later ([Architecture](CREATIVE-ARCHITECTURE.md), section 8).
- No client login. Clients use secret links.
- No freelancer login. Freelancers are cost records.
- No own quote or service catalogue. Invoicing and Catalogue own those.
- No timesheet approval, leave or public-holiday capacity, or per-person capacity.

Full list: [Limits and roadmap](CREATIVE-LIMITS-AND-ROADMAP.md).
