# CRM: automation guide

How to make the CRM do routine work for you: build lists that stay current, score and hand out leads, react to changes, run follow-up journeys, and report. Each part says what it does, what it will not do, and gives an example you can copy. The exact limits are in [06](06-BUSINESS-RULES.md); this page is about using them.

Most automation tools need `CRM_ADMIN` (scoring, routing, workflows, custom fields). Segments, campaigns and scheduled reports currently need `CUSTOMER_UPDATE` (see [05](05-PERMISSIONS-AND-ACCESS.md) on why that is too broad). Targets need `CRM_TARGETS_MANAGE`.

**Before you start.** Everything here applies to leads and customers made by hand, through a web form or API, or by conversion. **It does not apply to imported records** (see [12](12-DECISIONS-AND-OPEN-ITEMS.md), O4). After an import, use **Run routing** and the segment tools instead.

## Segments

A segment is a saved question: "everyone who matches all of these conditions". Membership is **worked out each time you look**, so a segment is never out of date and never needs refreshing.

- At most 50 segments; at most 10 conditions each; a customer must meet **every** condition (there is no "or"; make two segments).
- The screen shows the first 200 members and the total. The export gives all of them, up to 50,000.
- Conditions you can use: type, status, source, stage, owner (can be "unassigned"), tag, deal value, created or updated within or older than N days (up to 3,650), email and phone set or not set, and any custom field.

**Examples**

| Aim | Conditions |
|---|---|
| Warm website leads nobody has picked up | Type is Lead, Source is Website, Owner is Unassigned |
| Customers gone quiet | Type is Customer, Updated older than 180 days |
| Big deals to review | Deal value greater than 100,000, Stage is not Won |
| Gauteng customers with no phone | Custom field `region` is Gauteng, Phone is not set |

**Using a segment.** Open it to see members, export it, or add everyone in it to a campaign. Adding from a segment adds **the people it matches now**; people who match later are not added automatically.

**Cautions.** A segment is a view, not a permission: anyone who can read customers can see everyone in it.

## Scoring and routing

### Scoring

Scoring ranks leads so people call the best ones first.

- A rule is a name, a condition and **points from -100 to 100** (not zero).
- A lead's score is the **sum** of the points of every rule it matches, **kept between 0 and 100**.
- **Hot** is 60 or more, **Warm** 30 or more, **Cold** below 30. The reasons are shown beside the score ("Website (+20)").
- Conditions look at: source, stage, deal value, has email, has phone, has owner, tag.

**Example set**

| Rule | Condition | Points |
|---|---|---|
| Came from a referral | Source is Referral | +30 |
| Has a deal value of 50,000 or more | Deal value at least 50,000 | +25 |
| Left an email | Has email is yes | +10 |
| Left a phone number | Has phone is yes | +10 |
| Cold advert click, no details | Source is Advert | -10 |

A lead that is a referral with a 60,000 deal and an email scores 65, which is Hot.

**Cautions.** The score is recalculated from the rules, so changing a rule changes scores. A lead with no deal value never matches a deal-value rule, so it does not lose or gain from it.

### Routing

Routing hands new, unowned leads to people.

- Rules are tried in order; **the first that matches wins**. Put narrow rules first and a catch-all last.
- A rule has 1 to 20 people, each once. Leads go to them **in turn**.
- A person who is no longer a user of the account is skipped. If nobody in a rule can take it, the next matching rule is tried.
- Routing acts only on a lead **nobody owns**. It never takes a lead from its owner.
- **Run routing** gives every open, unowned lead to the first rule that fits; use it after an import.

**Example order**

1. Source is Referral, deal value at least 100,000, goes to the sales manager only.
2. Source is Website, shared between Thandi, Sipho and Lerato in turn.
3. No condition, shared between everyone, as the catch-all.

If rule 2's three people all leave, the lead falls through to rule 3, so keep a catch-all.

## Workflows

A workflow is "when this happens, do this". It reacts to a change and does one thing.

- Up to 30 per account and 10 per trigger.
- **Triggers:** a lead is created; a lead changes stage (optionally only to one chosen stage); an opportunity is won.
- **Actions** (one each): create a task (text up to 500 characters, due in 0 to 365 days), add a tag (up to 50 characters), assign an owner, or notify the owner (a message up to 500 characters).
- Conditions are the same as scoring, and a workflow with no condition applies to every lead.
- A workflow runs **just after** the change is saved, separately. If it fails, the change **stays** and the failure is logged; each run is recorded in the workflow log with its result.

**Examples**

| Aim | Trigger | Condition | Action |
|---|---|---|---|
| Call new web leads within a day | Lead created | Source is Website | Create task "Call this lead", due in 1 day |
| Mark big enquiries | Lead created | Deal value at least 100,000 | Add tag `key-account` |
| Chase a proposal | Stage changed to Qualified | Has owner is yes | Create task "Send proposal", due in 3 days |
| Tell the owner of a win | Opportunity won | none | Notify owner "Well done, handover to delivery" |
| Give leftover leads a home | Lead created | Has owner is no | Assign owner (the team lead) |

**Cautions.**

- "Assign owner" and routing can both act on a new lead. Routing runs first and only acts on unowned leads, so give a workflow like the last one a "Has owner is no" condition.
- A task made for a lead that has no owner may have nobody to remind (see O6 in [12](12-DECISIONS-AND-OPEN-ITEMS.md)); route or assign first.
- Test a new workflow by creating one lead that should trigger it and looking in the workflow log.

## Campaigns and journeys

A campaign is a group of people worked through a **journey**: a list of steps with a day offset. It is for **internal follow-up work**, not for sending marketing email (the steps are the same four actions as workflows; see [09](09-COMPLIANCE-AND-DATA-PROTECTION.md)).

- Up to 50 campaigns; 10 steps each; 2,000 people each; 500 added at once.
- A step runs on its day offset from the day the person was **added** (day 0 to 365, never before the step above it).
- The journey runs **once a day at 06:45**. The campaign must be active and today inside its dates.
- Someone who has **responded or converted**, or whose lead is won or lost, **leaves** the journey.
- Status moves: Draft to Active; Active to Paused or Completed; Paused to Active or Completed. A **finished** campaign cannot be restarted. You must **pause** a campaign to change its steps or delete it. A draft with nobody in it cannot start.
- Member status (Added, Contacted, Responded, Converted) is set by hand. Response rate and conversion rate are percentages of everyone added.

**Example: a three-step follow-up for trade-show leads**

| Day | Action |
|---|---|
| 0 | Create task "Send thank-you and brochure" |
| 3 | Create task "Phone to ask what they need" |
| 10 | Add tag `cold-trade-show` and notify the owner "No reply in 10 days" |

Create it as a draft, add the people from the "Trade show November" segment, check the steps, then start it. Mark people **Responded** as they reply so they drop out of the later steps.

## Reports and targets

- **Funnel**: how many leads reached each stage, the stage-to-stage conversion, and the average time spent in each stage.
- **Sources**: leads, wins and win rate for each lead source.
- **Lost reasons**: lost leads grouped by reason, with count and value.
- Stage weights used for forecasting: Prospecting 10, Qualified 25, Proposal 50, Negotiation 75, Won 100, Lost 0.

### Scheduled reports

Email a report on a schedule. Three kinds (Pipeline, Sources, Funnel); weekly (sent Monday) or monthly (sent on the 1st); at most 20 schedules and 20 recipients each. **No recipients means the account's administrators.** The job runs at **06:15**, and a schedule is never sent twice in one day.

Example: "Monday pipeline" (Pipeline, weekly) to the sales manager and the owner; "Month-end sources" (Sources, monthly) to the marketing lead.

### Sales targets

One target per person per month (period like `2026-12`); setting it again replaces it. Progress counts a deal **in the month it was marked won**, in the account's time zone, credited to **its owner**. A win with no owner counts for nobody, so make sure every opportunity has an owner before month-end. Rows are ordered most achieved first.

## Putting it together: a new-lead process

1. Make **custom fields** for what you need to ask (for example region).
2. Add **scoring** rules so the best leads show as Hot.
3. Add **routing** rules so a new lead lands with one person.
4. Add a **workflow** "when a lead is created, create a call task due tomorrow".
5. Point the web form at **lead capture** ([15](15-INTEGRATIONS-GUIDE.md#lead-capture)).
6. Add a **webhook** if another system should know ([15](15-INTEGRATIONS-GUIDE.md#webhooks)).
7. Send one test lead and check: it has an owner, a score, a task, and a message in the webhook log.
8. Schedule the **Monday pipeline** report.

Run this test again after any change to rules.
