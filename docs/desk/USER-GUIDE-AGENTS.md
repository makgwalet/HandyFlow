# Desk user guide for agents and team leads

How to work in Desk day to day. What you see depends on your permissions (section 1). Behind-the-scenes rules are in [BUSINESS-RULES.md](BUSINESS-RULES.md); setup is in [ADMIN-GUIDE.md](ADMIN-GUIDE.md).

## 1. What you can see and do

| If you have | You can |
|---|---|
| `DESK_READ` | Open Desk, read tickets you are allowed to see, browse the catalogue, knowledge base, problems and changes |
| plus `DESK_MANAGE` | Create and work tickets, reply, assign, change status, attach files, work approvals, create problem/change records, write articles, see reports |
| plus `DESK_VIEW_ALL` | See every ordinary ticket in the company |
| plus `DESK_ADMIN` | Also the Setup screens |
| `DESK_CONFIDENTIAL` | See confidential tickets and the access log |

Without `DESK_VIEW_ALL` you see only tickets you raised, tickets assigned to you, tickets waiting for your approval, and tickets owned by a team you belong to. A ticket you may not see simply does not exist for you ("not found"). That is deliberate.

## 2. The Tickets screen

Open **Desk Support > Tickets**.

- **The strip of numbers** at the top (open, in progress, waiting, resolved, urgent, SLA breached, helpdesk, internal, SLA met 30 days, resolved 30 days, and a customer rating card for managers) counts only tickets you can see. A plan-usage warning may appear above it at 80% or 90%.
- **The list.** Search by subject or number, and filter by status, channel (helpdesk or internal), priority and type. Each row shows the reference, subject, requester, priority, status, assignee, type and how much SLA time is left. **Search and the Export button work on the tickets loaded on screen (up to 200 newest), not the whole history.** For older tickets, use the filters or ask for a report.
- **Export** downloads the tickets currently on screen as a CSV. (The fuller CSV, with resolved dates and more, is under Reports and needs the Enterprise plan.)
- **New Ticket** opens the creation form (section 3).

## 3. Creating a ticket

Press **New Ticket**.

1. **Who:** requester name (required), email, phone. Add an email if you want the person to receive replies and the tracking link.
2. **What:** subject and description (required; description up to 10,000 characters).
3. **Type:** only the types your company's profile offers (for example incident, service request, enquiry, complaint).
4. **Impact and urgency:** choose both and the **priority follows your company's grid.** If you pick a different priority, a box asks "Why not X?"; the reason is required and is kept on the ticket ("set by hand").
5. **Channel:** helpdesk (a customer request) or internal (staff to staff). Internal does not hide it; it only labels it.
6. **Category** (optional), and an internal note (the "notes" box, for context only staff see). **The form has no assignee field.**
7. **Confidential** (if you hold `DESK_MANAGE`): tick it for HR, payroll, legal or other sensitive matters, choose the category, and optionally name up to 25 other people who may see it. Do this **now**, not later: a ticket that begins ordinary may already have notified the shared inbox.

After saving, the ticket gets a reference such as `HD-2026-000123`, and its SLA deadlines are set. The company's shared address is told of new (non-confidential) tickets.

## 4. Working a ticket

Click a row to open it. The header shows reference, status, priority and the **status buttons**; a small link icon copies the customer's tracking link. The tabs are **Thread**, **Details**, **Files**, **Access** and **Notes**.

### 4.1 Thread and Notes
- **Thread** is the public conversation: what the customer wrote and what you replied. A reply is emailed to the requester if they gave an address. If email-in is set up, they can answer by replying to that email.
- **Notes** are internal. Customers never see them. Use them for hand-over and context. System notes (approval decisions, reopening, automation) appear here too, written by "Automation: <rule name>" where a rule did it.
- Above the reply box, **Suggested articles** shows knowledge articles matching the ticket. Click one to add its title (and the customer link, for customer-readable articles) to your reply.

### 4.2 Status buttons
Which buttons you see depends on the status:

| Button | Shown when the ticket is | Effect |
|---|---|---|
| **Start working** | Open, waiting on client, waiting on 3rd party | To In progress; resumes the SLA clock |
| **Waiting on client** | Open, In progress | Pauses the SLA clock |
| **Waiting on 3rd party** | Open, In progress | Pauses the SLA clock |
| **Mark resolved** | any open status | Resolved; emails the customer with a 1 to 5 rating request |
| **Close ticket** | Resolved | Finishes it. A closed ticket is read-only; if the customer writes again, a *new linked follow-up ticket* is created |
| **Re-open** | Resolved, Closed | Back to Open |

The server also allows closing a ticket straight from an open status, but the screen offers Close only after Resolved. A catalogue request waiting for approval hides Start and Resolve until it is decided.

### 4.3 Details
Type, impact, urgency, and "(set by hand)" with the reason if priority was overridden; category; the **first-response and resolution deadlines** and whether working hours apply; **SLA history** (warnings and misses); **Reopened n times** and "Follow-up to ..." links; **Customer rating** once given; **Approval** state with the approve/decline box for the approver; **Linked records** (problems, changes, major incidents this ticket belongs to). **The screen cannot edit a ticket after it is created** (subject, description, category, priority, type, impact and urgency). The server supports it (`PUT /tickets/{id}`, `POST /tickets/{id}/classify`), and a priority change moves the deadlines, but no button calls them yet. See [KNOWN-LIMITS-AND-ROADMAP.md](KNOWN-LIMITS-AND-ROADMAP.md).

### 4.4 Files
Attach a file (PDF, PNG, JPEG, Word or Excel, up to 10 MB, 20 per ticket). Tick "let the customer see it" to share. Each file is checked on upload; a file the virus scanner flags is refused, and one that could not be scanned may be marked "Not scanned". Share or hide a file later, download it (it always saves rather than opens), or remove it for good. Customers can add their own files (5 MB, 10 per ticket) while the ticket is open.

### 4.5 Access (teams and confidential)
- **Team:** put the ticket in a team (needs `DESK_MANAGE`) so its members see it, or take it out.
- **Confidential:** the person who raised it, the assignee, or a `DESK_CONFIDENTIAL` holder can mark or lift confidentiality, set the category and the access list (up to 25 people). Opening a confidential ticket and downloading its files is logged; `DESK_CONFIDENTIAL` holders can read that log here.

### 4.6 Assigning
The server can assign a ticket to any active person in your company (`POST /tickets/{id}/assign/{userId}`) and emails them, but **the Desk screens have no assign control today**, so assignment currently happens through an automation rule (assign to a person or team), by putting the ticket in a team (Access tab), or through the API. A person on the ticket's team sees it; an assignee sees it and receives customer-reply alerts. Treat this as a known gap.

## 5. When the customer replies

You are told by email (the assignee, or the shared address if unassigned). What happens to the ticket:

| It was | Now |
|---|---|
| Open, in progress, waiting on a third party | Reply added |
| Waiting on customer | Back to In progress; the clock restarts |
| Resolved, within your company's reopen window (default 7 days) | Reopens as In progress; you are emailed that it reopened |
| Resolved after the window, or closed | A new follow-up ticket, linked both ways |

## 6. Service catalogue and approvals

- **Service catalogue** lists what your company offers. Open an item to read its form. If you hold `DESK_MANAGE` you can **raise a request for someone** by filling in the questions: it becomes an ordinary ticket with the answers written into the description.
- **Approvals** (needs `DESK_MANAGE`) is your queue of requests waiting for your decision (administrators see all). Open one, read it, and **Approve** or **Decline** (a decline needs a reason and closes the ticket). You cannot approve something you raised yourself. The requester is emailed the decision.

## 7. Knowledge base

**Service > Knowledge base** lists articles with search and a status filter. Create an article (title, summary, plain-text body, audience) as a draft, then **publish** it. Archive articles that are out of date. The list shows how many people found each article helpful. Prefer clear, short, step-by-step text; there is no formatting or images.

## 8. Problems, changes and major incidents

**Service > Problems & changes** has three kinds of record. They are *not* tickets: they sit above tickets and link to them.

| Kind | Use it when | Key rules |
|---|---|---|
| **Problem** | Several tickets share one underlying cause | New → Investigating → Known error (needs a workaround) or Resolved (needs root cause and resolution) → Closed |
| **Change** (Enterprise plan) | Planned work that could affect service | Needs implementation plan, back-out plan and a window; high risk also needs a test plan. Standard low-risk changes are approved on sending; others need the named approver |
| **Major incident** (Business and Enterprise) | A serious outage you are handling now | Declare with a severity (SEV1 to SEV3); Resolved needs the resolution; Closed needs a review |

Each record has a **timeline** of notes and status moves. **Link tickets** by their reference (up to 200 per record); you can link only tickets you can see, and never confidential ones. A ticket shows its records under Details. Resolving a problem does not close its tickets; do that on the tickets. If two people edit at once, the second is asked to reload.

If you cannot create a change or declare a major incident, your plan does not include it. Ask your administrator.

## 9. Reports

**Service > Reports** (needs `DESK_MANAGE`). Choose the last 7, 30 or 90 days or your own dates (up to a year). You see tickets created and resolved, open now, SLA met, late first responses, a daily chart (with "Show as a table"), breakdowns by priority, type and status, and open tickets by age. Enterprise adds response and resolution times, ratings, category and agent analysis and **Download tickets (CSV)** (up to 5,000 rows). The numbers cover only tickets you may see.

## 10. Customer ratings

When you resolve a ticket the customer is invited to rate it 1 to 5. You see the rating on the ticket; managers see a 30-day average card. A reopened ticket keeps its old rating until the customer rates again.

## 11. Quick answers

| Question | Answer |
|---|---|
| I can't find a ticket a colleague mentioned | You may not be allowed to see it (not yours, not your team's, or confidential). Ask them to assign it, add you, or put it in your team |
| The button I need is missing | The status does not allow it, or an approval is pending, or you lack `DESK_MANAGE` |
| Can I delete a ticket? | No. Close it. Deleting is not offered |
| How do I assign a ticket? | There is no assign button yet; use a team (Access tab) or an automation rule, or ask an administrator to use the API |
| The customer says they never got the email | Check the requester's email on Details; copy the tracking link (link icon) and send it another way |
| My search doesn't find an old ticket | Search covers the tickets loaded on screen (newest 200); filter or use Reports |
| I raised a ticket and it isn't in my list | Check the filters; check that you did not set it confidential with a list that excludes your team (you, as creator, always see it) |
| Why was the priority set to something I didn't choose? | You gave impact and urgency; the company's grid decided. Choose another priority and write why |
