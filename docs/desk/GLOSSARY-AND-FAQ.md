# Desk glossary and frequently asked questions

## Glossary

| Term | Meaning in Desk |
|---|---|
| **Agent** | A person who works tickets: holds `DESK_MANAGE` or `DESK_ADMIN`. Agents are counted on the company's plan |
| **Approval** | A decision by a named approver on a catalogue request or a change. Approve, or decline with a reason |
| **Automation rule** | "When something happens to a ticket, if conditions match, do these actions." Needs the advanced automation feature |
| **Breach** | A ticket passed its resolution deadline (or its first response is overdue). Flagged by the hourly sweep |
| **Calendar (Desk calendar)** | The company's working hours, work days, time zone and holidays, used when SLA clocks count working time only |
| **Catalogue item** | A service customers or staff can request, with a short form and an optional approver |
| **Category** | A label for the kind of ticket (for example Billing). Switched off, never deleted |
| **Change** | A planned piece of work that could affect service, with plans, a window and approval. A record, not a ticket |
| **Channel** | `HELPDESK` (customer-facing) or `INTERNAL` (staff to staff). Describes the request; grants no access |
| **Confidential ticket** | A ticket restricted to its creator, assignee, approver, named access list and `DESK_CONFIDENTIAL` holders (HR, payroll, legal, other) |
| **CSAT** | Customer satisfaction: a 1 to 5 rating plus an optional comment, once per ticket |
| **Draft / published / archived** | Knowledge-article states. Customers see only published, customer-readable articles |
| **Follow-up ticket** | A new ticket linked to an older one, created when a customer replies to a closed ticket or after the reopen window |
| **First response** | The first public staff reply. Has its own deadline |
| **Impact / urgency** | How widely and how soon something matters (low, medium, high). Together they set the priority through the grid |
| **Known error** | A problem whose cause is understood and has a workaround |
| **Major incident** | A serious outage being handled now, with severity SEV1 to SEV3, a resolution and a closing review. A record |
| **Meter** | A counted plan quantity: agents, tickets this month, storage, knowledge articles, automation runs |
| **Operating profile** | `BUSINESS_HELPDESK` or `IT_ESM`; decides which ticket types exist |
| **Priority** | LOW, NORMAL, HIGH or URGENT; decides SLA hours |
| **Priority grid / matrix** | The 3x3 table from impact and urgency to priority; each company can change any cell |
| **Problem** | The underlying cause behind several tickets. A record |
| **Record** | A problem, a change or a major incident (not a ticket), with its own number (`PRB-`, `CHG-`, `MI-`) and timeline |
| **Reopen window** | Days after resolution during which a customer reply reopens the ticket rather than starting a follow-up |
| **Requester** | The person the ticket is for; may be a customer or a colleague |
| **Resolution deadline** | The time by which the ticket should be resolved (`due_at`) |
| **SLA** | Service-level agreement: the promised first-response and resolution times by priority |
| **SLA warning rule** | An opt-in email sent when X% of a ticket's time is used |
| **Snapshot** | SLA hours and the working-hours flag copied onto the ticket at creation so later policy edits do not change it |
| **Sweep** | The hourly job that flags breaches and sends warnings |
| **Team** | A queue: a group of agents; a ticket in a team is visible to its members |
| **Ticket token** | The long secret in a customer's tracking link and reply email address |
| **Tier / plan** | Starter, Growth, Business or Enterprise; sets limits and which features exist |
| **Tracking link** | `/support/<token>`: the private page where a customer follows and answers one ticket |
| **Visibility** | The rule deciding which tickets a person can see (not "everything for `DESK_READ`") |
| **`DESK_VIEW_ALL`** | Permission to see every ordinary ticket in the company |

## FAQ

### For agents

**Why can't I see a ticket my colleague mentioned?**
You may not be allowed to. Without `DESK_VIEW_ALL` you see only tickets you created, are assigned, approve, or that belong to your team; confidential tickets are narrower still. The system deliberately says "not found" so it does not reveal that the ticket exists. Ask the creator to put it in your team or ask an administrator.

**I can't find an assign button. Where is it?**
There isn't one yet; it is a known gap. Use a team (Access tab), an automation rule, or ask an administrator to assign through the API. See [KNOWN-LIMITS-AND-ROADMAP.md](KNOWN-LIMITS-AND-ROADMAP.md).

**Can I edit the subject or priority after saving?**
Not from the screen today. The server supports it; the screens do not yet.

**What does "(set by hand)" mean on a ticket's priority?**
The priority differs from what the impact and urgency grid gives, and the person who set it wrote a reason, shown beside it.

**The ticket has a clock icon / SLA time. When does the clock stop?**
It pauses while the ticket is waiting on the customer or a third party, and stops when the ticket is resolved. If the company counts working hours only, nights, weekends and listed holidays do not count.

**A customer replied to a resolved ticket and a different ticket appeared. Why?**
The reply came after the company's reopen window (default 7 days), so a linked follow-up was created instead of reopening. Both tickets show the link.

**What can a customer see?**
Their own messages, your public replies, files you have shared and their own uploads. Never internal notes, unshared files, approver names or settings.

**Can I delete a ticket or a file?**
Tickets cannot be deleted from Desk. Files can be removed, permanently.

### For administrators

**Why did some of my users lose sight of tickets after the update?**
The visibility rules arrived (patch 0283). People holding only `DESK_READ` now see their own, assigned, approver and team tickets. Roles with `DESK_MANAGE` or `DESK_ADMIN` were given `DESK_VIEW_ALL` automatically. Give `DESK_VIEW_ALL` to anyone else who should see everything.

**Who gets `DESK_CONFIDENTIAL`?**
Nobody automatically. Give it to the people who must be able to see all confidential matters (for example the HR lead), and keep the list short.

**Why are all my deadlines 72 hours?**
No SLA policy is set for those priorities. Defaults exist only for the original pilot company. Set all four priorities (through the API today).

**I turned on working hours but old tickets didn't change.**
By design: each ticket's clock mode is fixed when it is created.

**Can I change the ticket prefix?**
Yes, in Settings. It affects new tickets only; existing references are never rewritten.

**What counts as a ticket on my plan?**
Each ticket created counts once, in the South African month it was created, including follow-ups. Replies, status changes and notes do not count. Deleting or closing does not give the count back. Nothing is blocked unless an operator has switched hard caps on, and customers' tickets are always accepted.

**Do rules in Automation run on existing tickets?**
No; they run when a ticket is created, a customer replies or the status changes, from the moment you switch them on.

**Can I turn a ticket into a problem or change?**
Records are separate; create the problem or change and link the ticket(s) to it by reference number.

### For customers (suggested answers)

**Do I need an account?** No. You get a reference and a private link.

**I lost my link.** Ask the support team to resend it, or reply to any email they sent you (if email replies are on).

**Can others see my request?** Only people with your link, and the company's staff who are allowed to see it.

### For developers

**Where do I add a new rule?** A pure class in `desk/domain/model` with a test; call it from the service (ARCHITECTURE section 7).

**Why POST instead of PATCH for status?** Browsers block PATCH in cross-origin calls in this deployment.

**Why do some tests compile with `javac` alone?** The rule classes have no Spring dependency on purpose.

**Why does the list query and `DeskVisibilitySql` both exist?** One filters tickets for the list, one filters counts and reports in SQL. They must say the same thing; nothing enforces it (KNOWN-LIMITS O6).

**Can I read another module's tables from Desk?** No; add a facade. Desk may depend only on `shared`, `audittrail`, `documents` and `usage`.
