# Desk administrator guide

For the person who sets Desk up for a company. You need `DESK_ADMIN` for most of the Setup screens. Section names below match the left-hand menu under **Desk Support**. The rules behind each setting are in [BUSINESS-RULES.md](BUSINESS-RULES.md); technical settings (email-in, scanners, caps) are in [OPERATIONS-RUNBOOK.md](OPERATIONS-RUNBOOK.md).

## 1. Before you start: decide these

| Decision | Why it matters | Where it is set |
|---|---|---|
| Operating profile: business helpdesk or IT / enterprise service management | Decides which ticket types exist | Settings |
| Who are the agents, and who may see all tickets | Agents are counted on your plan; `DESK_VIEW_ALL` shows every ordinary ticket | User management |
| Do you handle HR, payroll or legal matters in Desk | If yes, decide who holds `DESK_CONFIDENTIAL` | User management |
| SLA hours per priority; around the clock or working hours | Sets every deadline | Settings |
| Ticket prefix | Appears in every reference, such as `HD-2026-000123` | Settings |
| How long a resolved ticket can be reopened by a customer reply | Beyond it, a reply starts a new linked ticket | Settings |

## 2. Permissions for your people

Assign in user management (roles). Give people the smallest set they need.

| Person | Give them |
|---|---|
| Someone who raises tickets and follows their own | `DESK_READ` |
| An agent who works tickets | `DESK_READ`, `DESK_MANAGE`, and `DESK_VIEW_ALL` if they should see every ordinary ticket (roles that already had `DESK_MANAGE` received it automatically when this feature arrived) |
| The Desk administrator | the above plus `DESK_ADMIN` |
| Whoever handles confidential matters | `DESK_CONFIDENTIAL`; nobody has it by default |

**Check after the update that introduced visibility rules:** people holding only `DESK_READ` now see only tickets they created, are assigned, approve, or that belong to their team. If someone used to see everything and should still, give them `DESK_VIEW_ALL` (or put them in the team that owns the tickets).

## 3. Settings (Setup, Settings)

The screen is a set of cards. Change one card at a time and save.

1. **How your company runs Desk.** Choose *Operating profile*. This changes which ticket types the New Ticket form and the filter offer.
2. **Ticket numbers and reopening.**
   - *Ticket prefix*: 2 to 6 capital letters (default `HD`). A preview shows the next number. Changing it affects new tickets only.
   - *Reopening window in days*: 0 to 90 (default 7). A customer reply on a resolved ticket within the window reopens it; after it, a linked follow-up is created. 0 means always a follow-up.
   - *Reopen SLA policy*: **Restart** gives a fresh resolution deadline from the moment of reopening; **Continue** keeps the original deadline, which may already be past.
3. **Priority grid.** A 3x3 grid of impact against urgency. Each cell shows the priority it produces (built-in: the usual service-desk grid). Change any cell. Agents who choose a different priority than the grid gives must write a reason.
4. **Working hours for SLA clocks.** Set *Opens*, *Closes*, work days, *Time zone*, holidays (*Holiday date*, *Holiday name*), and the switch "count working hours only". The switch is **off by default**: until you turn it on, deadlines count around the clock. It applies to tickets created after you turn it on; existing tickets keep their original clock.
5. **SLA warnings.** Optional. Add up to 10 rules: *Clock* (first response or resolution), *Percent used* (for example 75), *Who to tell* (the assigned agent, or the company's contact address; an unassigned ticket falls back to the company address, except confidential ones). No rules means no warning emails. Each rule fires once per ticket.
6. **Customer portal.** Shows your public addresses and lets you copy them (section 8).

**SLA hours per priority have no screen yet.** They are held in the SLA policy and can be read and set only through the API (`GET /api/v1/desk/sla`, `PUT /api/v1/desk/sla`, one call per priority with `priority`, `firstResponseHours`, `resolutionHours`, both positive). Defaults were seeded only for the original pilot company (LOW 48/120, NORMAL 24/72, HIGH 8/24, URGENT 2/8 hours first response / resolution). **For any other company, have a developer or administrator set all four priorities before going live.** Where a priority has no row, the resolution deadline falls back to 72 hours and no first-response deadline is set at all (confirmed in `DeskService`).

**Plan and usage** (Settings, below the cards, for people with `DESK_MANAGE`): your tier, the meters (agents, tickets this month, file storage, knowledge articles, automation runs) and the limits. A warning strip appears above the ticket list at 80% and 90%. Limits shown are provisional placeholders until the owner approves real ones.

## 4. Categories (Setup, Categories)

Add, rename, recolour (`#RRGGBB`), describe, reorder (0 to 9999) or switch off categories. The list shows how many tickets use each. Names must be unique ignoring capitals. Switching one off stops it being offered on new tickets; existing tickets keep it. Categories cannot be deleted.

## 5. Teams (Setup, Teams)

A team is a queue. Create a team, switch it on or off, and choose its members. Put a ticket in a team from the ticket's **Access** tab (needs `DESK_MANAGE`); members then see it. Automation rules can also assign a team. Team membership never opens a confidential ticket.

## 6. Service catalogue (Service, Service catalogue)

For each service you offer: *name*, description, ticket type (default service request), impact and urgency (so priority follows the grid), optional category, a form of up to 20 questions (short text, long text, number, date, choice list, yes/no; required or not; reorder with the arrows), whether to **show on the customer page**, and optionally one **approver**.

- Retire an item by switching it off. Never delete: old requests keep their meaning.
- With an approver, the request waits until the approver (or a Desk administrator) approves; a decline needs a reason and closes the ticket. Pick approvers who hold `DESK_MANAGE`, or they cannot press Approve.
- Keep forms short. Many long answers can exceed the 10,000-character description limit and the request is then refused.
- If you later change the company's profile so an item's ticket type is no longer offered, requests for that item fail until you edit the item.

## 7. Knowledge base (Service, Knowledge base)

Write articles with a title, summary, plain-text body and audience (staff only, or customers can read). An article starts as a **draft**; publish it to make it live, archive it to retire it. Customers see only published, customer-readable articles and get up to three suggestions while writing a request. Agents see suggested articles above the reply box on every open ticket. Helpfulness counts are a guide only.

## 8. Customer portal addresses

Settings, *Customer portal* shows your company's address part (slug). The public pages are:

| Page | Address |
|---|---|
| Submit a request | `/support/new/<slug>` |
| Service catalogue | `/support/catalogue/<slug>` |
| Knowledge base | `/support/kb/<slug>` |
| A customer's own ticket | `/support/<ticket token>` (sent in emails; staff can copy it from the ticket) |

Put the first three on your website or in your email signature. Do not publish ticket links.

## 9. Automation (Setup, Automation)

Requires the **advanced automation** feature (Business and Enterprise plans). A rule has a trigger (ticket created, customer replied, status changed), conditions (channel, type, priority, category, words in the subject or description, and the new status), and up to 5 actions (assign to a person, put in a team, set category, set priority, add an internal note). Up to 50 rules. Test a new rule on a few tickets and read "What ran recently" (Done, Partly done, Failed with the reason). Rules never touch confidential or closed tickets, never trigger other rules, and run as the person whose action triggered them. Examples:

- *New tickets about "invoice" → set category Billing and assign to the Finance team.*
- *Customer replied on a high-priority ticket → add an internal note "Customer waiting".*
- *Status changed to resolved with category Complaint → add a note to ask the manager to review.*

## 10. Reports (Service, Reports)

Needs `DESK_MANAGE`. Pick a period and read volumes, SLA, ageing and breakdowns. Enterprise plans add response and resolution times, ratings, category and agent analysis, and CSV download. Remember that every figure shows only the tickets the viewer may see, so a manager and an agent see different totals.

## 11. Go-live checklist

1. Profile chosen; ticket prefix set; preview looks right.
2. SLA hours set for all four priorities (through the API, see section 3); working-hours switch decided; holidays entered for the year.
3. Priority grid reviewed.
4. Categories created; teams created and populated.
5. Roles assigned: agents have `DESK_MANAGE`; those who should see everything have `DESK_VIEW_ALL`; `DESK_CONFIDENTIAL` held by a named few.
6. Catalogue items and a handful of knowledge articles published.
7. Customer pages opened in a private browser window while signed out: submit a test request, follow the tracking link, reply, check the email arrives with a working link.
8. A test confidential ticket raised and confirmed invisible to a `DESK_VIEW_ALL`-only user.
9. SLA warning rules, if any, tested (create a ticket with a short policy and wait, or ask your developer to run the sweep).
10. Operator checks from [OPERATIONS-RUNBOOK.md](OPERATIONS-RUNBOOK.md) section 2 done: frontend URL, scanner, email-in if wanted, and no proxy without the rate-limit change.

## 12. Everyday administration

| Task | How |
|---|---|
| A new agent joins | Give them a role with `DESK_READ` and `DESK_MANAGE` (and `DESK_VIEW_ALL` if appropriate); add them to a team |
| An agent leaves | There is no assign screen: put their tickets in a team that others work, or reassign through the API; remove them from teams; deactivate the user |
| Public holiday added | Settings, Working hours, add the date |
| Priority policy changed | Edit the SLA policy through the API; existing tickets keep their snapshot; changing a ticket's priority (API only today) recalculates it |
| A confidential ticket needs a different audience | The creator, the assignee or a `DESK_CONFIDENTIAL` holder edits its access list on the ticket's Access tab |
| Plan warning appears | Review the meters; remove unneeded files or ask the owner about the plan. Nothing is blocked unless a hard cap has been switched on |
