# Tasks module: status of the 2026-12-17 review (TSK-01 to TSK-12)

State after patch 0833. "Built" means written and checked as described in `TASKS_CHANGELOG.md`; none of it has run under Maven or in a browser yet.

| Finding | Subject | State | Patch |
|---|---|---|---|
| TSK-01 | Private boards, board members | Built as two visibilities, company-wide (default) and members-only. Administrators can always open a members-only board and it is logged. Not built: per-board roles, a separate "team" level, guests, a notice to people when they are added. | 0824-0825 |
| TSK-02 | Timesheet CSV formula injection | Built | 0817 |
| TSK-03 | Read-only people cannot comment, tick, complete or log time | Built: `TASKS_CONTRIBUTE` (V1364) | 0818 |
| TSK-04 | Comments notify only the assignee | Built: assignee, creator, followers and people mentioned are told, never someone outside a members-only board. Followers hear about comments only. | 0822, 0827 |
| TSK-05 | No activity history | Built (time, create, assign, move, complete, due date, priority, link, comment). Not built: edits to title or description, checklist and attachment events. | 0820-0822 |
| TSK-06 | Time entries cannot be edited or deleted | Built (author or manager; history keeps a record). No approval lock yet. | 0820-0821 |
| TSK-07 | Linked record not checked | Built | 0819 |
| TSK-08 | N+1 lookups | Built for the lists and board view. The single-task view still uses a few queries per task, on purpose. | 0819 |
| TSK-09 | Overdue mailed once then silence | Built, off by default: a company can switch on one 08:00 summary per person of overdue and soon-due tasks, replacing the per-task alerts for that company. | 0828 |
| TSK-10 | Assignee list reads users directly | Built as "active users only". Not built: limit to people who can open Tasks. | 0819 |
| TSK-11 | Plan limits not enforced (`ENTITLEMENT_ENFORCE=false`) | Built in 0959 (screens in 0961) as OFF / MONITOR / ENFORCE per company, off by default; the number is set by a platform administrator and none is shipped. Counts people with open tasks; ENFORCE only refuses giving a task to a new person. | 0959 |
| TSK-12 | `tags` column unused | Built: tags on tasks (up to 10, 30 characters each), shown on cards, filterable on the board. | 0829 |

Repeating tasks (0833): every N days, weeks or months; the next copy is made when the task is finished.

Saved views (0832): save a set of board filters under a name, for yourself only.

Bulk change (0831): select cards on a board and assign, set priority or due date, move or tag them together.

Subtasks: checklist items can be given an owner and due date (0830); full subtasks as their own cards are not built.

Not built from the larger plan: projects and portfolios, full subtasks and dependencies, rules and automation, templates, workload view, timesheet approval, guest access, the "My work" page across modules, bulk change and saved filters, the HTML-engine PDF.

Members-only boards: set under board settings, Access tab (needs `TASKS_ADMIN`). Existing boards were not changed.

Department and approver (0970, server only): an optional HR department and an optional approver per task. A task with an approver can only be finished by that person or a Tasks administrator. Screens in 0971. Asking for sign-off now tells the approver, and the approver can send a task back with a comment (0990 on the server; the Send back button is in 0991).

Permissions now: `TASKS_READ`, `TASKS_CONTRIBUTE` (new), `TASKS_MANAGE`, `TASKS_ADMIN`.
