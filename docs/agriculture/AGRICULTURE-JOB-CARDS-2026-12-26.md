# Agriculture job cards (patch 1034)

A job card is a piece of farm work given to a worker: what to do, where, by when, a checklist, the hours worked, photos, and a supervisor's approval. It is the first item of the attached module plan (B1, "Field Worker task engine") that was not already in the code. The plan's price and edition figures are **not** loaded; nothing here changes what anyone pays.

## What the owner chose (26 Dec 2026)

- Own tables in Agriculture, not the platform Tasks module (Tasks knows nothing about farm access).
- First version: assign and complete, checklist and photos, supervisor approval, hours per card.
- Two new rights: `AGRICULTURE_TASK_EXECUTE` (worker) and `AGRICULTURE_TASK_MANAGE` (supervisor).

## How a card moves

```
OPEN --assign--> ASSIGNED --start--> IN_PROGRESS --hand in--> SUBMITTED --approve--> APPROVED (locked)
                                         ^                       |
                                         +------ send back ------+   (a reason is required)
OPEN, ASSIGNED, IN_PROGRESS and SUBMITTED can be cancelled (a reason is required). APPROVED and CANCELLED never change again.
```

- Handing in needs a card that is being worked; a hand-in note is optional. Unticked checklist steps do not block it: the supervisor sees "3 of 5 done" and decides.
- A card handed in is read-only except for photos. Sending it back returns it to the worker with the supervisor's reason.
- **The person who did the work cannot approve it.** This uses the platform's separation-of-duties check (`SeparationOfDutiesChecker`): the same person is refused with `SAME_PERSON` while somebody else holds `AGRICULTURE_TASK_MANAGE`; if nobody else does, it is allowed and an audit event is written, as for other approvals on the platform.
- Giving a started card to someone else puts it back to "assigned" and clears the start time.

## Who sees what

| Person | Holds | Can |
|---|---|---|
| Worker | `AGRICULTURE_READ` + `AGRICULTURE_TASK_EXECUTE` | See only the cards given to them. Start, tick steps, add or remove their own hours, add photos, hand in. A card of someone else answers "not found". |
| Supervisor | `AGRICULTURE_READ` + `AGRICULTURE_TASK_MANAGE` | See every card of the farms they may use. Create, edit, assign, add steps, approve, send back, cancel. May also work a card on the worker's behalf (for example when the worker phones it in). |

Both rights are registered by V1514 but **granted to no role**. The owner gives them to roles (two starting templates were added: "Job card worker" and "Job card supervisor"). A person limited to certain farms (farm access, 0791 to 0795) only sees and creates cards on those farms, and a card can only be given to someone allowed on its farm.

## Routes (18)

All under `/api/v1/agriculture`. All check that the Agriculture module is bought (`FeatureGuard`).

| Route | Right |
|---|---|
| `GET /farms/{farmId}/job-cards`, `GET /job-cards`, `GET /job-cards/{id}` | READ and (EXECUTE or MANAGE) |
| `POST /farms/{farmId}/job-cards`, `PUT /job-cards/{id}`, `POST .../assign`, `.../approve`, `.../send-back`, `.../cancel`, `.../checklist` | MANAGE |
| `POST .../start`, `.../submit`, `PATCH .../checklist/{itemId}`, `POST .../time`, `DELETE .../time/{timeId}`, `POST .../evidence` | EXECUTE or MANAGE |
| `GET .../evidence`, `GET /job-cards/evidence/{evidenceId}/download` | READ and (EXECUTE or MANAGE) |

The only delete is an hours line, and only while the card is still being worked. A worker can remove only their own lines. There is no detach for photos (they are evidence), and no delete for a card (cancel it).

## Farm access

The farm-access guard reads the URL. `AgFarmRouteRules` now places: `/farms/{farmId}/job-cards` (a farm), `/job-cards` (a summary: the service lists only the farms the person may use and refuses a `?farmId=` they may not use), `/job-cards/{id}/...` (a record of its farm, found by `AgFarmResolver`), and `/job-cards/evidence/{id}/download` (evidence, joined to the card's farm). A restricted person's request for another farm's card answers "not found", as for every other record.

## Data (V1514)

`ag_job_cards`, `ag_job_card_items` (checklist), `ag_job_card_time` (hours). All carry `tenant_id`; status, priority, job type and hours are CHECK-constrained; the status list is the same list as `AgJobCardRules` (a test compares them). Hours are a **record of time worked on a card**. Nothing reads them yet: not payroll, not farm labour costing. That link is a later, separate decision.

## Not in this patch (on purpose)

- **Crews** (a card for more than one worker) and **recurring cards** ("every Monday"). One worker per card for now.
- **The phone app.** The server is ready for it (the same routes, and photos are the normal evidence upload), but the HandyFarm app has no job card screen yet. Offline queueing of job card steps needs its own change in the app's queue (its test pins exactly which writes may queue), so it was not slipped in.
- **Reminders** for overdue cards. The list marks a card overdue (`overdue: true`), nothing is sent.
- **Costing**: no link to labour cost entries, no wage rates, no piece-work.
- **A job card from a finding**: for example "treat this animal" from a health event. Cards link to an area, group or crop cycle only.

## Checks

- Pure rules (`AgJobCardRulesTest`, 10) and entity behaviour (`AgJobCardTest`, 10), the farm-access rules (`AgFarmRouteRulesTest`, new job card case).
- Source-wiring test `AgJobCardWiringTest` (10): the right on each of the 18 routes, scoped photo calls, the approval check, tenant on every query, no `IS NULL` parameter, no setter on hours, migration registers the permissions and grants none.
- Existing pinned counts updated: 196 to 214 routes (`AgricultureFarmRouteCoverageTest`, `AgricultureFarmRouteAuditTest`: A 41, B 8, C 146, D 19; no-id routes 19).
- **Not run:** Maven, Spring, Hibernate (the entities, the repository query and the service against a real database), a request through the real security chain, the web screen in a browser, a phone.
