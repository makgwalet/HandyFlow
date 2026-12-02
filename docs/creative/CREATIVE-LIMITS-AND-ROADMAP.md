# Creative: limits, open decisions and roadmap

One place for everything Creative does not do yet. Collected from the build notes on 2 December 2026.

## 1. Open decisions (need the owner)

| # | Decision | Recommendation |
|---|---|---|
| 1 | Hide buttons by permission in the screens? | Yes. Server already refuses; this is a usability fix |
| 2 | Retention and erase rules for client files and personal information | Define before onboarding clients with strict requirements |
| 3 | Object storage for files | Yes, before real volume |
| 4 | Should a producer log or approve freelancer cost? | Keep finance only until a separate approver exists |
| 5 | AI assistance | Deferred. Revisit after a data-protection decision (see [Architecture](CREATIVE-ARCHITECTURE.md), section 8) |
| 6 | Client scope-change approval online | Add to the client page, same rules as proof approval |

## 2. Known limits by area

### Security and access
- Client approving or rejecting through an emailed link bypasses job status rules.
- Assignee, person and task ids in requests are not checked against the company's users (a task is checked against the job).
- Job responses show budget and quoted amount to every reader.
- No virus scan on Creative uploads.
- Client links are bearer tokens: no password, no identity beyond what the client types.
- No "my jobs only" restriction.
- Screens show buttons the user cannot use.

### Files
- Default storage is the main database. No object-store provider.
- Uploads are base64 in JSON: heavy for 50 MB files.
- Older proofs and deliverables still hold base64 in the database; no migration job.
- Deleting a job, asset or link keeps stored files.
- No per-company storage quota, no thumbnails or previews in the asset library, no folders or collections.
- Deliverables from before file storage cannot go in a delivery package (re-upload).

### Jobs, plan and workload
- Task and milestone order is creation order (no drag to reorder). No dependencies, reminders or checklists.
- Templates: no screen to edit tasks (API allows it); applying twice duplicates; no default assignees; templates are not linked to jobs; cannot create the job itself.
- Workload: planned by estimate and due date only; whole estimate in the due week; no leave, holidays or per-person capacity; logged time for the current week only.
- No timer, weekly timesheet or time approval.

### Proofs, revisions and scope
- A client asking for changes (emailed link or client page) moves the job to revision but does not create a numbered round.
- The "Request revision" button does not ask for a reason yet (API accepts one).
- Scope changes are recorded by staff; the client cannot approve them online; approved changes do not change the quote or invoice.
- Certificate is not digitally signed; made fresh each time; older proofs without checksums show "not available"; multi-approver proofs do not list each approver.
- Proofs with several approvers cannot be decided from the client page.
- The client cannot write free comments on the client page.

### Money
- Revenue is the quote plus approved scope changes, not what was invoiced or paid.
- Period for reports is the job's creation date.
- No comparison with a previous period, trend chart, per-service profitability, or budget versus actual across jobs.
- INVOICED is set when the last draft invoice is raised, not when issued or paid.
- Freelancer: exchange rates typed by hand; one freelancer per job; no cross-job reports; billable is a reporting flag only; counted in hours or days, not value; documents PDF or image only.
- Retainers: no proration, rollover or pause; full fee for every month in the term; time added after billing is not billed; customer fixed at creation; changes apply to unbilled months.
- Quote, invoice and retainer invoices are **drafts**: nothing is issued or sent until someone does it in Invoicing.

### Client pages and delivery
- Delivery: no download password, no per-download notification to the team, no zip, counted per file.
- Client page: no invoice payment link; audit holds the typed name, not the client's address.

### Platform
- Starting roles: a deleted one cannot be restored from a screen; the Roles screen does not mark which started as templates; a role ever named by an invitation cannot be deleted; renaming does not sign anyone out.
- Companies that already had a role called PRODUCER, FINANCE or CLIENT-SERVICE got no starting role of that name.
- No usage metering or limits (users, storage, active jobs).
- No dashboard of customer-facing SLAs.

### Verification
- Nothing compiled or run; no browser check; no migrations run on a real database; see [Test plan](CREATIVE-TEST-PLAN.md).

## 3. Suggested roadmap

| Priority | Item | Why | Rough size |
|---|---|---|---|
| 1 | Run everything: compile, tests, migrations, one end-to-end pass | Nothing has been proven | 1 to 2 days |
| 2 | Hide buttons by permission | Removes the main user-facing confusion | Small |
| 3 | Apply status rules to client approve/reject | Closes a known gap | Small |
| 4 | Validate assignee, person and task ids against the company | Closes a known gap | Small |
| 5 | Object-store provider and streamed uploads | Scale and cost | Medium |
| 6 | Virus scan on uploads (reuse `DocumentScanner`) | Client-facing risk | Small |
| 7 | Retention and erase | Compliance | Medium |
| 8 | Revision rounds from client change requests | Accurate revision counts and allowance enforcement | Small |
| 9 | Client approval of scope changes on the client page | Fewer manual steps | Medium |
| 10 | Hide budget and quote from readers without finance | Consistency with Costing | Small |
| 11 | Timesheet approval and capacity per person (leave, part-time) | Better workload and cost | Medium |
| 12 | Per-service profitability, period comparison, trend charts | Management reporting | Medium |
| 13 | Retainer proration and rollover | Commercial flexibility | Medium |
| 14 | Template editor and default assignees | Faster planning | Small |
| 15 | Controlled AI assistance | Only after the data decision | Large |

## 4. Not planned

Client logins, freelancer logins, an own quote or catalogue engine, replacing Invoicing, and sending client data to an AI provider without an explicit company setting and a human review step.
