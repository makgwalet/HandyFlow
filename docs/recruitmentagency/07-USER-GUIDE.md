# Recruitment Agency: user guide for agency staff

Written for recruiters, billing staff and the agency owner. Section names match the sidebar. If a button is missing, you probably lack the permission (see `05-SECURITY-AND-PERMISSIONS.md`).

## 1. First-time setup (admin)

1. **Agency settings**: agency name, email (it receives all notices), phone, address, logo, default fee %, PEA registration number.
2. Decide the two checks: *Require valid consent to submit* and *Require an agreement in force*. Both start off. Turn them on when you want the system to refuse a submission without them.
3. Add clients (Clients → Add client), their contacts, and an agreement for each (Agreements tab: Draft → Activate; upload the signed copy).
4. Make sure Accounting has the accounts used for invoices (codes 1100, 4000 and 2100) and a bank account linked, or journals will go to the posting-problems queue.

## 2. A day in the agency

### Dashboard
**Needs your attention** lists what to act on, each item linking to where: overdue invoices, credit notes needed, guarantees ending within 2 weeks, applications waiting to be screened, quiet roles, agreements and consents ending within 30 days, failed guarantees with no replacement, interviews in the next 7 days. Tiles below summarise work, money and compliance.

### Pipeline
Everyone in play across all clients on one board, oldest first. A warning shows when someone has no valid consent. Click a card to open the role.

## 3. Roles

**Create**: Roles → New role. Fill in the brief; the right-hand panel shows completeness and any wording problems with reasons. If wording is flagged you must tick that you have checked it. Copy the advert text from the role if you want to use it elsewhere.

**Add candidates**: open the role → Add a candidate. *Best matches* ranks the pool with plain reasons and warnings; *Search the pool* is a normal search. Pick where they came from.

**Move them**: Being considered list: Screen (score 1–5 and notes) → Shortlist → **Submit** to the client. Reject needs a reason. If submission is refused (no consent or agreement) the message says which; fix it and try again.

**After submission** (Submitted to the client list): move through client review, interview, offer. When the client confirms, **Mark placed** and enter the offered salary; the fee % and its source are calculated and stored. Then create the invoice (Billing, or the client's Invoices tab).

**Guarantee**: the daily check completes placements at the end of the guarantee. If a placement fails its guarantee, use **Fail guarantee**, issue a credit note if needed, and **Open replacement search** to create the replacement role.

**Candidates see this role** (button on the role): switch on and write the short text candidates will read. The role must be open.

## 4. Candidates

**Pool tabs**: Available, In process, Placed, Do not contact, Everyone. **Filters** (skills, town, province, start, right to work, years, CV) narrow every tab; **Save these filters** shares a named search with the agency.

**Candidate page** has, top to bottom: facts and warnings, summary and skills, CV (Open CV, Read CV for details), where they were put forward, consent, interviews, assessments, client feedback, messages and calls, **History** (one timeline), activity.

| Task | How |
|---|---|
| Add consent | Consent button: purpose, how given, date, end date (default 24 months), reference |
| Withdraw consent | On the consent row, with a reason (records are never edited) |
| Read a CV for details | **Read CV for details** → tick lines → Review and apply → check the form → Save. Nothing saves by itself. Scans cannot be read |
| Invite to the candidate portal | Portal button; invite goes to the email on file and lasts 7 days |
| Record an assessment | Assessments → + Record; set pending or completed; attach the report |
| Record client feedback | Client feedback → + Record: placement, who at the client, view, rating, comment |
| Log a call | Messages and calls → log with direction, channel, short note |
| See everything | History card, filter by type, Show more |

**Erasure requests** appear at the top of Candidates. Erase (cannot be undone) or Refuse with a reason the candidate will see. Erasing is blocked while the person has open applications or placements in progress.

## 5. Interviews

On a role: Interviews → + Book interview. Choose a person already being considered, date, time, length, kind, link/number/address, interviewer. Leave **Email the candidate an invite** ticked to send the invite with a calendar file.

| Action | Effect |
|---|---|
| Move | New time; ticked → new email replaces the calendar entry; candidate's answer cleared |
| Done | Record the result now or later: overall rating, recommendation, scores per criterion |
| Cancel | Optionally emails a cancellation (only if an invite had gone) |
| No-show | Closes it |
| Email invite / Resend | For bookings made without the tick, or to resend |
| Send text | One SMS with the reply link; only when you press it |

The candidate can **Confirm** or **Decline** from the link in any email or SMS. "Candidate confirmed" or "cannot make it" shows on the interview; a decline also emails the agency address. You decide whether to move or cancel.

If the candidate has no email, or is erased or do-not-contact, the invite and text buttons are hidden.

## 6. Clients

Client page tabs: Overview (figures and signals), Roles, Placements, Agreements, Invoices, Contacts, Activity, Portal Access. Log every call or meeting in Activity with a follow-up date; the dashboard and overview show follow-ups due. Invite a client contact to the portal from Portal Access.

## 7. Billing

Billing lists invoices across all clients: owed, overdue, credit note needed, drafts, paid, all.

| Task | Notes |
|---|---|
| Create invoice | From a placed placement; one per placement; replacement placements cannot be invoiced |
| Send | Drafts only |
| Record payment | Choose the bank account; invoice must be sent; cannot exceed the balance; pressing twice records once |
| Credit note | Part or full with a reason; VAT pro rata; reverses the journal |
| Record refund | After crediting a paid invoice; cannot exceed what is due; records money you have already paid out |

If a journal cannot be posted, it appears in Accounting's posting-problems queue. Fix the account setup there and retry.

## 8. Temps

**Create an assignment**: Temps → Assignments → New. Candidate, client, role, start (and end), pay rate, bill rate (not below pay), overtime threshold and multipliers, Sunday and public-holiday multipliers. Check the pay rate against the minimum wage yourself.

**Each week**: open the assignment → Timesheets → enter hours per day in quarter hours → tick **holiday** on any one-off public holiday → Save → Submit. The week line shows regular, overtime, Sunday and holiday hours and the value as last saved.

**Approval** (billing staff): Waiting for approval shows what the client said (Confirmed, Disputed with comment, Not answered). A disputed week cannot be approved: send it back with a reason, correct, resubmit. Approving freezes the amounts.

**Invoice**: Approved and ready to bill → **Invoice** per client. All approved unbilled weeks go on one draft invoice; send it from Billing. Download **Timesheet schedule (PDF)** from Temp invoices to send with it.

**Pay**: Payroll export → date range → CSV. It is gross pay before deductions. Export each week once; the same range twice repeats the rows.

## 9. Reports

Application funnel, where placements come from, time to fill, placements and fees, billing by client, guarantee watch, money owed (ageing), compliance exceptions. Date presets where they apply; totals row; CSV download.

## 10. Common messages and what to do

| Message | Meaning | Do |
|---|---|---|
| CONSENT_REQUIRED | Settings require consent to submit | Record consent, or have an admin change the setting |
| AGREEMENT_REQUIRED | Settings require an agreement in force | Activate an agreement for the client |
| Invoice cannot take a payment | Invoice not sent, fully paid, or a credit note is pending | Send it, or issue the credit note first |
| Wording needs checking | The advert check flagged text | Fix it or tick that you checked it |
| Could not email | No email address, mail server problem | The record is saved; fix and use Resend |
| Candidate cannot be booked | Erased or do-not-contact | Choose another candidate |
| A disputed week cannot be approved | The client disputed the hours | Send back, correct, resubmit |
