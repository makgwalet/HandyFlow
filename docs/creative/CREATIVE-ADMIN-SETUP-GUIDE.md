# Creative: administrator and setup guide

For the person who looks after a company's HandyFlow account, and for whoever deploys it.

## 1. Before anyone uses Creative

| Check | Where | Why |
|---|---|---|
| The company's subscription includes the **creative** module | Billing / subscription | Every `/api/v1/creative/` request is blocked by the module entitlement filter without it, and the creative controllers also call the module guard |
| Customers exist in CRM | CRM | A job needs a linked customer to be quoted, put on a retainer or grouped by client |
| VAT status is set | Company settings | Invoicing and retainer invoices take VAT from it. Creative's own figures exclude VAT |
| Invoicing is available | Subscription | Quote and invoice buttons depend on it |
| Email works | Platform mail settings | Proof, delivery and reminder emails |
| Public address of the app is set (`app.frontend.url`) | Server settings | Links in emails use it. If unset they point to `https://app.handyflow.co.za` |

## 2. First-day checklist

1. Open **Settings → Team → Roles** and look for the three starting roles (section 3).
2. Give each person the role that matches their work. Use more than one role for people who do two jobs.
3. Set up at least one **finance** person. Without one, nobody can see margins, rates, retainers or reports, and nobody can log freelancer cost.
4. Ask finance to set the **default hourly rate** on each job (or each job type's habit) before people log time, or accept that unrated hours cost nothing.
5. Create one job template for your most common job. Save it from a real plan (Plan tab, "Save this plan as a template").
6. Do one end-to-end dry run on a test customer: enquiry → job → quote (draft) → proof → client approval → deliver → draft invoice. Delete the draft quote and invoice in Invoicing afterwards.
7. Decide your policy for client links: expiry days for deliveries, whether the client page may approve, who creates the client page.

## 3. Roles and permissions

### The permissions

| Permission | Meaning |
|---|---|
| `CREATIVE_READ` | See everything non-financial in Creative: jobs, briefs, proofs, plans, assets, deliveries, workload, enquiries |
| `CREATIVE_PRODUCE` | Run a job: create, change, move and delete jobs; upload proofs and deliverables; plan, milestones, tasks; deliveries; assets; templates |
| `CREATIVE_CLIENT` | Client-facing work: create, change, lose and reopen enquiries; save a brief |
| `CREATIVE_MANAGE` | The older umbrella: does everything PRODUCE and CLIENT do, plus the shared items. Kept so nobody lost access on upgrade |
| `CREATIVE_FINANCE` | Money: Overview, reports, retainers, default rate, other costs, freelancers, and quote and invoice from a job |

Shared between produce and client work: convert an enquiry, set proof approvers and send a proof, team comments, scope changes, the client page link, logging time.

The complete endpoint-by-permission table is in the [permissions matrix](CREATIVE-PERMISSIONS-MATRIX.md).

### The three starting roles

Each company gets these when it registers (existing companies got them from migration V1042, moved to the narrower permissions by V1043 when still untouched and unused):

| Role | Permissions at start | For |
|---|---|---|
| PRODUCER | CREATIVE_READ, CREATIVE_PRODUCE, CUSTOMER_READ | Project managers, creative leads |
| CLIENT-SERVICE | CREATIVE_READ, CREATIVE_CLIENT, CUSTOMER_READ | Account managers |
| FINANCE | CREATIVE_READ, CREATIVE_FINANCE, INVOICE_READ, CUSTOMER_READ, REPORT_VIEW | Finance staff |

They are ordinary, editable roles. You can rename, clone, delete or change them. They are never re-created: if you delete one, later deployments do not bring it back, and changing a starting role does not affect companies that already have it. Nobody is given a starting role automatically. A company that already had a role of the same name kept its own.

If an older role still holds `CREATIVE_MANAGE`, it keeps working as before.

### Changing roles

- **Settings → Team → Roles**: Edit permissions, Rename, Clone, Delete (needs the role-management permission). ADMIN cannot be renamed, edited or deleted.
- A role held by any user, or named by any invitation, cannot be deleted. Clone it, move people across, then retire the old one by removing its permissions.
- You cannot grant a permission you do not hold.
- Changing a user's permissions takes effect at their next token refresh (their access token version is bumped).
- Role changes are written to the access log.

### Separation worth keeping

- Keep **CREATIVE_FINANCE** off producer roles if producers should not see margins, rates or freelancer cost.
- A person who must both produce and handle clients holds both `CREATIVE_PRODUCE` and `CREATIVE_CLIENT`.
- Keep at least two people able to hold ADMIN.

## 4. Settings that affect Creative

| Setting | Default | Effect |
|---|---|---|
| `app.frontend.url` | `https://app.handyflow.co.za` | Base of links in emails (proof approval, delivery, reminders) |
| `creative.reminder.unapproved-hours` | `48` | Hours a sent proof may wait before the daily reminder |
| `file-storage.provider` | database | Where files live. The default stores file bytes in the main database; `local` writes to server disk (debugging only). No object-store provider exists yet, and the platform's own note says the database default should be revisited before real volume ([Runbook](CREATIVE-OPERATIONS-RUNBOOK.md), section 3) |
| Company VAT settings | n/a | VAT on retainer and quote-based invoices |

Per-job settings are on the job: default hourly rate, internal budget, quote.

## 5. Policies you should write down

| Topic | Suggested policy |
|---|---|
| Client links | Short expiry for sensitive work (7 to 14 days), longer for ongoing jobs. The link is the only key: anyone with it can use it until it expires or is withdrawn |
| Client page actions | Off by default. Turn on only for clients who will approve from the page. With more than one approver each uses their own emailed link |
| Withdrawing | Withdraw links when a job is cancelled or a client contact leaves |
| Rates | Decide who sets the default hourly rate (finance only) and when. Changing it later does not change logged entries |
| Freelancers | Approve an entry only when you hold their invoice or timesheet. Attach it as a document |
| Scope changes | Record the client's agreement before approving; invoice the extra through Invoicing |
| Billing | Create retainer invoices only after month end; check hours first |
| Files | Only the listed file types are accepted. Large video should be shared by delivery link, not email |

## 6. Joiners, movers, leavers

- **Joiner**: invite with the right role. They receive no Creative access without a role holding at least `CREATIVE_READ`.
- **Mover**: change roles; remember to remove finance if the new job does not need money.
- **Leaver**: deactivate the user. Tasks keep their name; reassign open tasks. Their client links stay valid: withdraw any they created that should end.

## 7. Offboarding a client

1. Withdraw the client page link and any delivery links.
2. Check the job statuses (finish or cancel open jobs).
3. Export what you need: Reports CSV, certificates for approved proofs, delivery files.
4. Files and records are kept (jobs are soft-deleted; stored files are not deleted). There is no automatic retention or deletion in Creative. See [Security and privacy](CREATIVE-SECURITY-AND-PRIVACY.md), section 6.
