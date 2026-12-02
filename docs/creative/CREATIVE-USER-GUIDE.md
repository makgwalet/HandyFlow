# Creative: user guide

Written from the code, not from the screens: button wording may differ slightly, and the screens were not opened in a browser. If a button you need is missing, check your role (section 14) before assuming a fault.

## 0. Finding your way

Creative has a menu with these sections. You only see the ones your role allows.

| Section | What is in it | Needs |
|---|---|---|
| Overview | Studio figures: jobs in progress, waiting on clients, overdue, retainers, last 90 days margin | Finance permission |
| Enquiries | Prospective work not yet a job | Read |
| Jobs | The job list and each job | Read |
| Workload | People against weeks | Read |
| Assets | The asset library | Read |
| Retainers | Monthly agreements | Finance permission |
| Reports | Profitability by client, type or job | Finance permission |

Opening a job shows tabs: **Details, Brief, Proofs, Deliverables, Plan, Costing, Scope, Delivery, Client page**. The Quote card sits on the job.

## 1. Quick start for a new studio

1. Ask your administrator to give the right people the Producer, Client-service and Finance roles (Admin guide, section 3).
2. Make sure the customer exists in CRM. Jobs link to customers.
3. Capture an enquiry or create a job.
4. Fill in the brief, plan the work, send a proof, deliver, invoice.

## 2. Enquiries

An enquiry is a possible job that has not been agreed. States: NEW, CONVERTED, LOST.

- **Add an enquiry** (Enquiries section): name of the client or contact, email, what they asked for.
- **Edit** while it is NEW.
- **Convert to job**: creates a job in BRIEFING with the customer, contact and message carried over. The enquiry keeps the job's id. Anyone who may run jobs or deal with clients can do this.
- **Mark lost** with a reason. A lost enquiry can be **reopened**.
- Every move is checked: you cannot convert a lost enquiry or lose a converted one.

## 3. Creating a job and its brief

1. Jobs → **New job**. Give a title. Search for the customer to link it (the link is needed to raise a quote or put the job on a retainer). Set job type, due date, internal budget if you have one, and an assignee.
2. A job starts in **BRIEFING**.
3. **Brief tab**: fill in objectives, target audience, key message, tone, deliverables, references, constraints and who approves. Save as a whole.
   - The brief is **complete** when objectives, audience and deliverables are filled. The tab tells you what is missing.
   - An incomplete brief does not stop work. It is a prompt, not a gate.
   - The older free-text brief is still there under the form.
4. **Details tab**: edit job details. To **clear** a field (due date, budget, notes) use the clear option; leaving a field blank on save keeps the old value.

A deleted job disappears from every list and cannot be opened or changed.

## 4. Planning the work

### Plan tab
- **Milestones** are stages (for example "Concepts", "Final artwork"). **Tasks** belong to the job and optionally to a milestone, with assignee, due date and estimated hours.
- A milestone can be **completed** only when none of its tasks is open. A finished milestone does not accept new tasks. Reopen it first.
- A milestone that still has tasks cannot be deleted.
- Progress is done tasks over all tasks.
- The plan can be changed only while the job is live (not delivered, invoiced or cancelled).

### Job templates
- At the top of the Plan tab: pick a template, choose a start date, **Add tasks**. Tasks with a stage name go under a milestone of that name. Due dates are the start date plus each task's days. Nothing is assigned.
- **Save this plan as a template** copies the job's tasks, stages and estimates. Due dates become "days after the earliest due date".
- Applying twice adds the tasks twice.
- At most 100 tasks per template and 200 templates per company.

### Workload section
- Shows each person's estimated hours per week against the hours per week you set (default 40). A person is flagged **over capacity** if any week exceeds it.
- Tasks are counted in the week they are due. Tasks due before today are **late**; beyond the last week, **later**; without a date, **no date**; without an estimate add no hours and are counted separately. Unassigned tasks have their own row.
- It plans from estimates and due dates only. Leave and holidays are not considered.

## 5. Time and cost (Costing tab)

### Logging time (anyone who works on jobs)
- Add an entry: date, hours (0.01 to 24), optional task, optional person, note, and **Billable** (default on).
- An entry takes the job's default hourly rate when it is logged. Editing an entry without a rate keeps its old rate, so changing the default later does not rewrite history.
- With no rate at all the hours still count, the cost does not, and the screen says "hours with no rate".
- **Not billable** hours still cost money. The flag is for reporting.
- You can change time until the job is cancelled or invoiced.

### What people without the finance permission see
Hours, dates, people, notes and the count of unrated hours. No rates, costs, quote, budget or margin. Any rate they type is ignored.

### What finance sees and does
- Quoted amount, approved scope changes, staff cost, freelancer cost, other costs, total cost, margin, margin percent, budget used.
- Set the **default hourly rate**.
- Add **other costs**: description, supplier, amount excluding VAT, date.
- The Costing numbers are explained in [Business rules](CREATIVE-BUSINESS-RULES.md), section 3.

## 6. Proofs and client approval

### Upload a proof (Proofs tab)
- Upload a file. Allowed: png, jpg, jpeg, gif, webp, pdf, mp4, m4v, mov, webm; 50 MB maximum; a preview image 2 MB maximum. The file's real contents must match its extension. SVG, HTML and programs are refused.
- Each upload is the next version. A new upload moves a live job to AWAITING_APPROVAL and supersedes the earlier pending proof.
- The system stores the file's SHA-256 checksum.

### Set approvers and send
- **Approvers**: one person, or several in sequence (each after the previous), or several in parallel (all at once). The approvals engine handles this.
- **Send** emails each approver a secret link (valid per the approvals engine's rules). Approvers need no account.

### Comments and review
- Staff can add team comments. Clients can comment from their link.
- Comments can be **pinned** on a point of an image or stamped with a **timecode** on a video.
- **Compare versions** puts two versions side by side.

### Client decision
- The client approves or rejects from the link. Approval moves the job to APPROVED. A client asking for changes moves it into revision.

### Certificate
- On an approved proof, **Download certificate** gives a PDF naming the approved version and file, its size and checksum, and a check result: VERIFIED, WARNING (the stored file no longer matches), or not available (older proof with no checksum, or an unreadable file). It is not digitally signed. It is made fresh each time.

## 7. Revisions and scope changes (Scope tab)

### Revision rounds
- Each **Revise** action writes a numbered round with an optional reason. The tab shows rounds used against the allowance from the quote.
- Going over the allowance is flagged, not blocked. No allowance on the quote means no limit.
- A client asking for changes on the emailed link or the client page moves the job to revision but does not create a numbered round (known limit).

### Scope changes
- For extra work: describe it, give the extra price (excluding VAT) and optional hours. It starts PROPOSED.
- Record the outcome: **Client agreed** (APPROVED), **Declined** (REJECTED) or **Withdraw**. Once decided it cannot be decided again.
- The client does not approve scope changes online. You record their agreement.
- Approved scope changes add to revenue in Costing and reports. They do **not** change the quote or invoice. Invoice the extra through Invoicing.
- Only while the job is live.

## 8. Quote and invoice

On the job's Quote card (needs the finance permission or the manage permission):

1. The job needs a linked customer.
2. **Create quote**: a **draft** quote appears in Invoicing. Nothing is sent. Review and send it there. One quote per job. The quoted amount follows the quote's subtotal. The quote's included scope, exclusions and revision rounds are stored on the job.
3. When the client accepts the quote in Invoicing, the Quote card offers **Invoice this %** (a deposit) and **Invoice what is left**.
4. The invoice is a **draft** in Invoicing. Issue it there.
5. A delivered job whose whole quote has been invoiced becomes **INVOICED**. This happens when the last draft invoice is raised, not when it is issued or paid.

## 9. Assets and delivery

### Asset library (Assets section)
- **New asset**: name, description, tags, first file. The kind (image, video, document) comes from the extension.
- **New version**: upload another file of the same kind. Old versions stay and can be downloaded. A version never changes.
- Search by text, tag, kind. The list shows the newest 500.
- Deleting an asset hides it; the files stay stored.

### Delivery packages (Delivery tab)
1. Choose files: the job's deliverables and/or pinned versions of library assets (up to 50).
2. Set the number of days the link lasts (default 14, 1 to 90). Optionally give the client's name and email, and **Send**.
3. The client opens the link and downloads files. No sign-in. Each download is counted.
4. **Extend** (counted from now) or **Withdraw** at once. A withdrawn link stays withdrawn. An expired link can be reopened by extending unless withdrawn.
- The package holds the exact file chosen, with its checksum, at the time it was made.
- A deliverable uploaded before file storage existed is refused with a message to upload it again.

### Deliverables tab
Upload final files to the job and download them. Deliver the job (**Deliver** action) only from APPROVED.

## 10. Freelancers (finance)

Freelancers are cost records on one job. They have no login.

1. On the Costing tab (finance only), **Add freelancer**: name, skill, rate type **HOURLY** or **DAILY**, rate, currency (rand when empty). For another currency, type the exchange rate to rand.
2. **Log an entry**: date, hours (up to 24) or days (up to 1), description, billable flag.
3. **Approve** the entry. Only then does it count in cost. Approving fixes the cost at the rate and exchange rate of that day, so a later change to the freelancer's rate does not change it.
4. To change or delete an approved entry, **Reopen** it first. That takes it out of cost.
5. **Documents**: attach the freelancer's invoice or timesheet (PDF or image, up to 20 per freelancer). Downloads are audited.
6. You cannot switch hourly/daily once entries exist, nor delete a freelancer with entries.
7. Changes are refused on a cancelled or invoiced job.

## 11. The client page

A per-job status link for the client (no account).

1. **Client page** tab → **Create link**. Set the expiry (1 to 365 days, default 30).
2. Choose whether the client **can approve or ask for changes** from the page (off by default) and whether to **show comment history**.
3. Copy the link and send it yourself.
4. **New link** withdraws the old one immediately. **Withdraw** stops it.

What the client sees: the company name, a short job reference, title, status, due date, progress, milestones, revisions used and left, proofs (with View), active delivery packages, the quote number, status and total (with the public quote link once the quote was sent), and the invoice number, status and total once it is no longer a draft.

What they never see: notes, costs, margins, rates, time, tasks, assignees or staff names. Staff comments appear (only when comment history is on) under the studio's name.

Approving from the page works only for a proof waiting on exactly one person, and only if actions are switched on. With several approvers, each uses their own emailed link.

## 12. Retainers (finance)

1. **Retainers** → New: customer, title, monthly fee (excluding VAT), included hours, rate for extra hours (optional), start date, optional end date.
2. **Link jobs**: only jobs for the same customer, each job on one retainer at a time.
3. Hours for a month are time entries on the retainer's jobs with a work date in that month.
4. For a **finished** month inside the term, **Create draft invoice**: a fee line, plus a second line for extra hours if hours exceed the allowance and a rate is set. VAT follows the company's VAT settings at month end. Issue it in Invoicing.
5. A month can be billed once. Hours over the allowance with no rate set show "no overage rate set" and are not charged.
6. Changes to fee or hours apply to months not yet billed.

## 13. Reports and Overview (finance)

- **Overview**: jobs in progress; waiting on the client (and how many have not moved for 7 days); overdue; due in 7 days; scope changes to decide; active retainers and monthly fees; finished retainer months not yet invoiced; last 90 days revenue, cost and margin, with up to five loss-making jobs.
- **Reports**: pick a period (default last 12 months, up to 5 years), group by **client, type or job**. Cancelled and deleted jobs are left out. Hours with no rate are shown separately so a margin is not flattered. **Export CSV**.
- A report reads at most 2,000 jobs and says so if it reaches that.

## 14. Why can't I see or do this?

| Symptom | Likely cause |
|---|---|
| No Overview, Retainers or Reports in the menu | You lack the finance permission |
| Costing tab shows hours only | Same |
| A button gives "access denied" | Your role does not allow that action. The screens show every button to anyone who can read; the server decides ([Permissions matrix](CREATIVE-PERMISSIONS-MATRIX.md)) |
| Cannot create a quote | The job has no linked customer, already has a quote, or is cancelled or invoiced |
| Cannot invoice | The quote is not ACCEPTED in Invoicing yet |
| "Invalid transition" (409) | The action is not allowed from the job's current status (see section 4 of the overview) |
| Cannot add time or costs | The job is cancelled or invoiced |
| Cannot add tasks or scope changes | The job is delivered, invoiced or cancelled |
| File refused | Wrong type, contents not matching the extension, or over the size limit |
| Delivery or client link says expired or withdrawn | Extend, or make a new link |
