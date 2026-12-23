# Tasks changelog

Owner decisions for round one (2026-12-17): safe fixes first, plus one new permission `TASKS_CONTRIBUTE`.
New boards stay company-wide by default; existing boards are never hidden from anyone. Everything else in the review
(private boards, projects, recurrence, rules, workload, timesheet approval) comes in later rounds, one decision at a time.

## 0991 — Send back with comments, on the task (web only)

On a task that is waiting for sign-off, the approver (or a Tasks administrator) sees "Send back with comments" under the approver box. It opens a comment box ("What needs to change"); "Send back" stays off until the comment has at least 5 characters (at most 2000), then uses the 0990 endpoint. When it succeeds the box closes and clears, the "waiting for sign-off" list, the task's history and the board refresh (so the comment shows under Comments), and a message says it was sent back. Cancel closes and clears the box. Nobody else sees the button, and it is not shown once there is no request waiting or the task is finished. A server refusal is shown as a message.
- Checks: 10 new web tests in 2 files (the 13 older panel tests still pass); 30 mutations all caught (3 missed at first: a redundant `!!myId` check removed, a comment-box length-limit test added); tsc 38 (same as before); Tasks suite 18 files, 105 tests. Not run: a real browser.

## 0990 — Sign-off notice and "return with comments" (server only, no migration)

Owner choices of 23 Dec 2026: the approver gets the same kind of in-app notice as for an assignment (no email); returning clears the request, adds the comment and tells the assignee; only the approver or a Tasks administrator may return a task.
- **Notice to the approver.** `POST /tasks/{taskId}/request-approval` (unchanged) now also tells the approver once, in the app only ("Sign-off asked: TITLE", opening the task), and adds a history line "Approval requested". Nobody is told when the approver asked themselves (a Tasks administrator who is also the approver).
- **Return with comments.** New `POST /api/v1/tasks/{taskId}/return-approval` with `{ "comment": ... }` (TASKS_CONTRIBUTE, MANAGE or ADMIN to reach it; the rule below decides who may). Only the task's approver or a Tasks administrator, only while a sign-off request is waiting, never on a finished task, and the comment must be 5 to 2000 characters. It clears the request (the assignee can ask again after making changes), adds the comment to the task as "Sent back for changes: ...", adds a history line "Approval returned" with a short piece of the comment, audits `TASK_APPROVAL_RETURNED`, and tells the assignee in the app ("Sent back for changes: TITLE"), unless they are the person who returned it. The task is not moved, completed or given a different approver.
- Two new notice kinds, `TASK_APPROVAL_REQUESTED` and `TASK_APPROVAL_RETURNED`, both in-app only. The existing "assigned to you" and comment notices are unchanged.
- Not built: a button on the task screen for the approver to return it (next patch), email for these notices, a notice when the approver signs off.
- Checks: `TasksApprovalReturnTest` (7) passes, with the older `TasksApprovalRulesTest` and `TasksApprovalWiringTest`; 43 of 43 breakages caught. **Not run:** Maven/Spring (the service now takes the notification service and the recipient resolver; nothing in the tests constructs it by hand), a real request through security, the notices on a real inbox.

## 0971 — Tasks screens for department and approver (web only)

- **Task detail:** two optional lines under Employee. "Department" and "Approver" are drop-downs for people with TASKS_MANAGE or ADMIN (the approver list leaves out the person the task is assigned to); everyone else sees them only when set. When there is an approver the box says in plain words who can mark it done and whether sign-off was asked for, and the person working on the task gets an "Ask NAME to sign off" button (once). On a finished task nothing can be changed and it says "Signed off by NAME". A department HR no longer lists is kept in the list so it is not lost.
- **Tasks home:** a "Waiting for your sign-off" list (silent when empty), next to the plan-limit banner; each row opens the task.
- No server change. Marking done still goes through the 0970 rule, so someone who is not the approver is refused with its message.
- Checks: 18 new web tests in 2 files; every mutation caught except one equivalent (an early return that both inner sections already imply), after one gap (the waiting-list refresh) was closed; tsc 38 (none in the new files); web Tasks suite 16 files and 97 tests. Not run: a real browser.

## 0970 — Department and approver on a task (migration V1489, server only)

Owner choices of 23 Dec 2026: "team" means the HR department; an approver is an optional sign-off, off by default.
- **Department.** New optional `tasks.department`. `PUT /api/v1/tasks/{taskId}/department` (TASKS_MANAGE or ADMIN) sets it, or clears it with an empty value. It must be a department that employees still employed (ACTIVE or ON_LEAVE) hold in HR; it is stored as HR spells it. Only a label for who the task is for: one named person still does the work, and nothing is hidden from or shown to anyone because of it. `GET /tasks/department-options` and `GET /tasks/by-department?name=` (both MANAGE or ADMIN, at most 200 and 500) list them. Audited as `TASK_DEPARTMENT_SET`.
- **Approver.** New optional `tasks.approver_id` and `approval_requested_at`. `PUT /tasks/{taskId}/approver` (MANAGE or ADMIN) names an active user of the same company, never the person the task is assigned to; clearing it is allowed; a finished task's approver cannot change; a new approver starts a fresh sign-off. Audited as `TASK_APPROVER_SET`. `POST /tasks/{taskId}/request-approval` (CONTRIBUTE, MANAGE or ADMIN) says it is ready, and needs an approver. Audited as `TASK_APPROVAL_REQUESTED`. `GET /tasks/{taskId}/assignment` shows department, approver and request; `GET /tasks/waiting-for-me` lists open tasks waiting for the caller's sign-off.
- **The one behaviour change, only for tasks that have an approver:** moving the task into a done column (board move, bulk move or the complete action) is refused unless the person is the approver or holds TASKS_ADMIN ("This task needs sign-off by NAME. Ask for approval instead."). A task cannot be given to its own approver. Tasks without an approver work exactly as before, and none has one at upgrade.
- **Not built:** screens for any of this (next patch), a notice to the approver when approval is requested (they find it under "waiting for me"), a "return with comments" step, an approver on the repeating copy of a task (the copy starts with none), limiting approvers to people who can open Tasks (active users only, as for assignees), external collaborators.
- Checked: `TasksApprovalRulesTest` (7) and `TasksApprovalWiringTest` (8) pass; 31 of 31 breakages caught (3 missed at first, tests tightened); V1489 run twice and every query run on scratch Postgres (departments, active-user check, other company invisible, approver name, waiting list, by-department, audit insert, existing rows untouched). **Not run:** Maven/Spring tests, `TasksServiceTest` (its constructor is unchanged: the hook is an optional field), a real request through security.

## 0961 — Tasks screens for the employee link and plan limit

Screens and read endpoints for the 0959 backend. Nothing changes unless someone uses it; a company with no plan limit sees no banner.
- **Task detail:** an "Employee (optional)" line. People with TASKS_MANAGE or TASKS_ADMIN can link, change or remove it from a list of employees who are still employed (names and job titles only). Everyone else sees the linked name, or nothing if there is none.
- **Tasks home:** a plan-limit banner, silent unless a limit is set, switched on (MONITOR or ENFORCE) and the company is near (80 percent), at or over it. A panel for managers lists open tasks linked to someone suspended, terminated or removed, each opening the task. It changes nothing by itself.
- **New read endpoints:** `GET /api/v1/tasks/{taskId}/employee` (TASKS_READ), `GET /api/v1/tasks/employee-options?q=` (TASKS_MANAGE or ADMIN, at most 50, names and job titles only), `GET /api/v1/tasks/leaver-tasks` (TASKS_MANAGE or ADMIN, at most 500).
- Checks: queries run on scratch Postgres; web tests 14 files and 79 tests pass; 5 of 7 logic mutations caught outright, the other 2 are equivalent. Not run: Spring/Maven tests, a real browser.

## 0959 — Employee link and plan limit (migration V1485)

Owner decisions of 23 Dec 2026: an explicit link between a task and an employee, but an employee is not the only kind of assignee; plan limits count active users in Tasks, with enforcement OFF, MONITOR or ENFORCE, no number built in and no per-task charges.
- **Employee link.** New optional `tasks.employee_id` (no foreign key, so Tasks does not depend on HR tables). `PUT /api/v1/tasks/{taskId}/employee` (TASKS_MANAGE or TASKS_ADMIN) sets or clears it. The employee must be in the same company and still employed (ACTIVE or ON_LEAVE; suspended, terminated or removed are refused). Every change is audited (`TASK_EMPLOYEE_LINK_SET`, before and after). The assignee stays a platform user; the employee is a second reference. `GET /api/v1/tasks/by-employee/{employeeId}` lists the open tasks that refer to an employee so they can be reassigned or closed when they leave; nothing is changed or deleted automatically.
- **Plan limit.** New table `tasks_plan_limits` (one row per company; none = OFF). `GET /api/v1/tasks/plan-limit` (TASKS_READ) shows enforcement, number, how many are counted and the band (NO_LIMIT, OK, NEAR from 80 percent, AT_LIMIT, OVER). A platform administrator sets it with `PUT /api/v1/admin/tasks/tenants/{tenantId}/plan-limit` (SUPERADMIN, audited as `TASKS_PLAN_LIMIT_SET`); the number comes from the commercial catalogue and none is shipped.
- **What is counted (my reading of "active users assigned to the Tasks module"; tell me if you want a different count):** the distinct ACTIVE users who are the assignee of at least one open (not done, not cancelled) task of the company.
- **What ENFORCE refuses:** creating a task for, or changing a task's assignee to, a user who is not already counted once the number is reached (HTTP 409, code `TASKS_PLAN_LIMIT`). Never refused: reading, working, editing, existing tasks, or giving a task to someone already counted. MONITOR and OFF never refuse.
- **Not built:** team or department assignment, external collaborators, a separate approver field, a web screen for either, a screen for the limit, automatic reassignment when an employee leaves. Checklist-item owners are not limited.
- **Checked:** `TasksEmployeePlanLimitTest` (8); 16 of 16 breakages caught (one was missed and the test was tightened); the new queries and V1485 (run twice, bad modes and a zero limit refused) on scratch Postgres. **Not run:** Maven/Spring, `TasksServiceTest` (its constructor is unchanged: the hook is an optional field), a real request.

## 0817 — Timesheet export guards against spreadsheet formulas (TSK-02)

- New `tasks/domain/rules/TasksCsv`: `text()` adds a leading apostrophe to anything a spreadsheet would run as a formula
  (`=`, `+`, `-`, `@`, tab, line break; leading spaces are skipped first), then quotes as before. `plain()` is for dates and hours.
- `TasksService.exportBoardTimesheetCsv` uses it for user, task and description. The old unguarded `csvCell` is gone.
- Output is otherwise the same: same columns, same order, same quoting. Only text that starts with a formula character changes.
- Tests: `TasksCsvTest` (rule, plus a source check that the export has no unguarded cell left).
- Built: yes. Not built (later rounds): everything else in the Tasks review.
- Not run: Maven/Spring tests (harness only).

## 0818 — TASKS_CONTRIBUTE: read-only people can comment, tick, complete their own tasks and log time (TSK-03)

Owner decision: one permission, `TASKS_CONTRIBUTE`.

- Migration `V1364`: adds `TASKS_CONTRIBUTE` and gives it to every role that holds `TASKS_MANAGE`. Nobody loses or gains anything on the
  day it runs. Roles that receive it get their tenant's token version raised (people sign in again once). A rerun grants nothing.
  Tested on a scratch database: a manager role received it, a read-only role did not, the token version rose once, the rerun changed nothing.
- Four routes now accept `TASKS_CONTRIBUTE` or `TASKS_MANAGE`: add comment, tick a checklist item, complete a task, log time.
  Everything else (create, edit, move, delete, attachments, adding/renaming/deleting checklist items, boards, columns) is unchanged.
- A contributor without `TASKS_MANAGE` may complete a task or tick its checklist only if it is assigned to them or created by them
  (`TasksAccessRules`). Anyone with `TASKS_MANAGE` can do it on any task, as before. Comments and time entries were already recorded
  against the signed-in user, so "log own time" needed no change.
- Web: "Mark done" shows for a contributor on a task assigned to them (`canMarkDone`). Comment, time and checklist controls were already
  visible to read-only users; they now work.
- To use it: give `TASKS_CONTRIBUTE` (with `TASKS_READ`) to a role that should take part but not edit.
- Tests: `TasksAccessRulesTest`, `TasksContributePermissionTest` (routes and migration), `tasks.canMarkDone.test.ts`.
- Not built: attachment upload for contributors, comment edit/delete, per-board permissions.

## 0819 — Batched task lists, active-only assignees, linked records checked (TSK-08, TSK-10, TSK-07)

Owner decisions: assignee picker lists active users only; a task link must point at a record that exists in the company.

- **TSK-08, N+1:** "My tasks", "Overdue", "Linked to a record" and a board with its tasks used to cost five queries per task.
  They now go through `toTaskResponses`, a fixed number of queries however long the list. The board load also fetches assignee names
  in one query instead of one per assignee. The card contents are the same; a deleted user still shows "Team Member".
- **TSK-10, assignee list:** `GET /api/v1/tasks/assignable-users` now returns only users whose status is ACTIVE. Tasks already assigned
  to a suspended user keep showing their name.
- **TSK-07, record link:** creating or editing a task with a linked record now checks that the record exists in your company and is not
  deleted (`TasksLinkRules` holds the fixed table per type: quotes, invoices, customers, leases, employees (HR or payroll), creative jobs,
  AP bills, properties, desk tickets). An unknown id is refused with 400 `INVALID_LINK` ("The linked quote was not found"). Existing links are
  not touched, and removing a link is never blocked. The SQL for all nine types was run against the real schema.
- Tests: `TasksLinkRulesTest`, `TasksServiceWiringTest`.
- Not built: showing the linked record's name on the card, the `tags` column (TSK-12), plan limits (TSK-11).

## 0820 — Edit and delete time entries; task history (TSK-06, first part of TSK-05)

Server only. The web screens come next (0821).

- **Time entries:** `PUT /api/v1/tasks/{id}/time/{logId}` edits hours, note and date (the date stays when none is sent);
  `DELETE /api/v1/tasks/{id}/time/{logId}` removes an entry. Both need `TASKS_CONTRIBUTE` or `TASKS_MANAGE`. A manager may change any entry;
  anyone else only the ones they logged themselves (403 otherwise). An entry from another task or company is "not found".
  Who logged it and when never change. There is no approval or lock yet; that arrives with timesheet approval.
- **Task history:** new table `task_activity` (`V1365`, add-only rows). This patch writes a line when time is logged, edited or
  deleted (an edit lists what changed; a delete keeps the hours, date and note). `GET /api/v1/tasks/{id}/activity` (TASKS_READ) returns the
  newest 200 lines. Later patches will add created, moved, assigned, completed and commented.
- Nothing existing changes except that logging time now also writes a history line.
- Tests: `TasksActivityRulesTest`, `TasksTimeEntryWiringTest`; `TasksContributePermissionTest` now expects six routes.
  The table and the insert/select SQL were run on scratch Postgres (twice, so the rerun is safe).
- Not built: the web screens (0821), history for other events, approval locks, deleting history (history is never edited).

## 0821 — Web: edit/delete time entries and a History tab

- Time tab: each log row has Edit and Delete for the person who logged it, and for anyone with `TASKS_MANAGE` on every row. Edit is inline
  (hours, date, note; zero hours is refused); Delete asks first and says the history keeps a record. The server still decides.
- New History tab on the task: who did what, newest first (`TaskHistory`). At this point it shows time logged, edited and deleted.
- Files: `TimeLogRow.tsx`, `TaskHistory.tsx`; rules `canChangeTimeLog` and `activityLabel` in `tasks.logic.ts`.
- Tests: `TimeLogRow.test.tsx`, `tasks.logic.rules.test.ts` (renamed from `tasks.canMarkDone.test.ts`). Pages/tasks folder: 17 pass;
  type-check shows no errors in `pages/tasks` (38 older errors elsewhere, same count as before).
- Not run: a real browser.

## 0822 — Full task history; comments notify the creator too (TSK-05, TSK-04)

- **History lines** are now written for: task created, assigned or unassigned (on create and on edit), moved to another column (a
  reorder inside the same column is not a move), completed, due date changed, priority changed, linked-record type changed, and comment
  added (the comment text is not copied into the history). Together with the time lines from 0820 this is the whole history. The web History tab
  already shows them; it now has plain-English names for each kind.
- **Move** now records who moved the task (the controller passes the signed-in user; the old call without a user still works and is
  credited to "System").
- **Comment notifications (TSK-04):** a comment now notifies the assignee **and the person who created the task**, never the commenter,
  never anyone twice (`TasksNotifyRules`). Before, only the assignee was told. This means one more notification for tasks created by someone
  other than the assignee. Watchers and @mentions are not built.
- Tests: `TasksNotifyRulesTest`, additions to `TasksActivityRulesTest` and `TasksTimeEntryWiringTest`; web label test.
  Mutations (move recorded on reorder, commenter notified, duplicate recipient, creator dropped) were each caught.
- Not run: Maven/Spring tests (the existing `TasksServiceTest` move and create tests now also hit the mocked JdbcTemplate for history; reading it
  suggests they are unaffected, but please confirm in the Maven run).

## 0824 — Members-only boards, server side (TSK-01)

Owner decision: existing and new boards stay company-wide; nothing changes until someone sets a board to members-only.
There are two visibilities, `COMPANY` and `MEMBERS`. There is no separate "team" level, because Tasks has no team list; "team-only" is a
members-only board with the team as its members.

- **Migration `V1366`:** `task_boards.visibility` (default `COMPANY`, only those two values allowed), `task_board_members`, and the add-only
  `task_board_audit`. A rerun changes nothing. Tested on scratch Postgres, including the access queries, the 30-minute de-duplication and the check constraint.
- **Who sees a members-only board:** its listed members, and anyone with `TASKS_ADMIN`. Everyone else gets "not found" for the board and
  for every task on it (comments, attachments, checklist, time and history included), and the board and its tasks drop out of the board list,
  "My tasks", "Overdue", "Linked to a record" and the summary counts.
- **Administrators:** an administrator who is not a member gets in, and each time (at most once every 30 minutes per person and board)
  a line is written to `task_board_audit`. A read-only support (impersonation) session is never a member or an administrator, so it cannot open them.
  Background jobs (the overdue and due-soon emails) are not affected: an assignee is still emailed about their own task.
- **New routes:** `GET /boards/{id}/access` (TASKS_READ, people who can see the board) lists visibility and members;
  `PUT /boards/{id}/access` (TASKS_ADMIN) sets it. Members must be active users of the company, a members-only board needs at least one member,
  and the change is recorded. `GET /boards/{id}/access-log` (TASKS_ADMIN) shows changes and administrator openings, newest 100.
- `BoardResponse` gains a `visibility` field.
- Tests: `TasksBoardAccessRulesTest`, `TasksBoardAccessWiringTest`. Five mutations (task check removed, administrators hidden from themselves,
  list filter removed, administrators locked out, empty member list allowed) were each caught.
- Not run: Maven/Spring tests; nothing has exercised these paths through a real request.
- Not built: the web screens (next patch), per-board roles (only members and administrators), guest access, a notice to members when they are added.

## 0825 — Web: members-only boards

- Board settings gets an **Access** tab (administrators): "Everyone who can use Tasks" or "Only chosen people" with a member checklist.
  Saving a members-only board with nobody chosen is blocked in the screen (the server blocks it too). People already on the board
  stay listed even if they have since been suspended, so they can be removed.
- The same tab shows the **access log**: changes to who can see the board, and administrators opening it as non-members.
- Board cards show "Members only" with a lock.
- Files: `BoardAccessPanel.tsx`; hooks `useBoardAccess`, `useBoardAccessLog`, `useSaveBoardAccess`; rules `accessProblem`, `toggleId`,
  `boardAuditLabel` in `tasks.logic.ts`.
- Tests: `BoardAccessPanel.test.tsx`, additions to `tasks.logic.rules.test.ts`. Pages/tasks folder: 27 pass; three mutations caught;
  type-check shows no errors in `pages/tasks` (38 older errors elsewhere, same count as before).
- Not run: a real browser.

## 0827 — Watchers and @mentions (TSK-04)

- **Follow a task:** new table `task_watchers` (`V1367`). `POST /{id}/watch`, `DELETE /{id}/watch` and `GET /{id}/watchers` (all TASKS_READ).
  You follow as yourself only, and only a task you can see; following twice does nothing. Nobody is added automatically.
- **Mentions:** a comment can carry `mentionIds` (people picked from a list, up to 20). Anyone who is not an active user of the company is ignored.
  The comment text is stored as typed ("@Name").
- **Who is told about a comment:** people mentioned (told they were mentioned), then the assignee, the creator and the watchers (told of the comment).
  Never the commenter, nobody twice (a mentioned person gets only the mention), and **nobody who cannot see the task's board**, so a members-only
  board's task title never reaches someone outside it. This also means an assignee or creator who is not a member of a members-only board is no
  longer told about comments on it.
- **Web:** a Follow / Stop following button with the list of followers on the Comments tab, and an "@ Mention…" picker under the comment box
  (only people still named in the text when you send are told).
- Only comments notify watchers. Other events (moved, completed, due date) do not.
- Tests: additions to `TasksNotifyRulesTest`, `TasksWatchersWiringTest`, updated `TasksTimeEntryWiringTest`, `TaskWatchButton.test.tsx`,
  mention tests. Mutations caught: visibility filter removed, duplicate guard removed, board check removed, idempotent insert removed
  (server); mention text check removed, wrong follow call (web). `V1367` and the follow/unfollow SQL were run on scratch Postgres.
- Not run: Maven/Spring tests, a real browser.
- Not built: notifying watchers of other events; mentioning with a typed "@" autocomplete (it is a picker).

## 0828 — Daily overdue digest (TSK-09)

- **Off by default.** New table `task_settings` (`V1368`), one row per company, `daily_digest` false until an administrator ticks the box on the Tasks boards screen
  (`GET /api/v1/tasks/settings` for anyone who can read Tasks, `PUT` for TASKS_ADMIN).
- **When on:** at 08:00 (Africa/Johannesburg) each person with open tasks that are overdue or due in the next 3 days gets one message
  (in-app and email, new type `TASK_DIGEST`) with counts and up to 10 tasks, most overdue first, then "and N more". Nobody with nothing due gets one.
- **Per-task alerts for that company stop** (due-in-3/1-days and overdue) because the digest covers them. The overdue alerts are not marked as sent,
  so switching the digest off brings them back. Other companies are untouched.
- **Members-only boards:** a task is listed only for an assignee who is a member of its board.
- Assigned/comment notices, other modules and companies that never switch it on are unchanged.
- Tests: `TasksDigestRulesTest` (5), `TasksDigestWiringTest` (5), `DigestSetting.test.tsx` (3). Mutations caught: per-task skip removed, board-visibility
  clause removed, window filter removed, empty-digest guard removed (server); inverted tick, load guard removed (web). The migration (twice) and the
  digest query were run on scratch Postgres with an open board, a members-only board, a non-member, a done task, a later task and another company.
- Not run: Maven/Spring tests, a real browser, a real send of the email.
- Not built: a per-person opt-out, a choice of send time, a weekly version.

## 0829 — Tags on tasks (TSK-12)

- The `tags` column that was never used now works. No migration: it is the existing `tasks.tags` text array, read and written directly, so existing tasks simply have no tags.
- **Rules:** up to 10 tags per task, up to 30 characters each. Spaces are trimmed and squeezed, blanks dropped, and the same tag in any letter case is kept once
  (first spelling wins). Too long, too many or control characters give a 400 `INVALID_TAGS` with a readable message.
- **API:** `CreateTaskRequest` and `UpdateTaskRequest` take an optional `tags` list. On update, leaving it out changes nothing; an empty list removes all tags. Older
  callers that never send tags behave exactly as before. `TaskResponse` gains a trailing `tags`. New `GET /api/v1/tasks/tags` (TASKS_READ) lists tags in use for
  suggestions, leaving out tags that appear only on members-only boards the viewer cannot open. Editing tags needs TASKS_MANAGE, like other task details.
- **Web:** a Tags field when creating a task and in the task details (type, press Enter or comma, cross to remove, suggestions from tags already used),
  up to three tag chips on each card, a "Filter by tag" drop-down on the board when any task has tags (kept in the page address), and the board search also matches tags.
- Tests: `TasksTagRulesTest` (6), `TasksTagsWiringTest` (7), `TagEditor.test.tsx` (8). Mutations caught: tag cleaning removed from rule, company check removed from the write,
  hidden-board filter removed, update-without-tags guard removed (server); tag filter removed, repeat check removed, remove button broken (web). The tag SQL
  (write, read, list, other-company write hitting nothing) was run on scratch Postgres.
- Not run: Maven/Spring tests, a real browser.
- Not built: tag colours, renaming a tag across tasks, tags on the "My tasks" list filter, plan limits on tags.

## 0830 — Checklist items with an owner and due date ("light subtasks")

- **What this is:** a checklist item can now be given to a person and a due date, so one task can be split into small jobs for different people. It is **not**
  a second tier of full tasks: items do not appear on the board, have no columns, comments or time, and the code's earlier decision to keep checklists flat stands.
  A full subtask (its own card) is still not built.
- **Migration `V1369`:** two optional columns on `task_checklist_items` (`assignee_id`, `due_date`). Every existing item keeps no owner and no date. Run twice on scratch Postgres.
- **API:** add and change accept an optional owner (must be a user of the company) and date; on change, leaving a field out keeps it, and `clearAssignee` / `clearDueDate` remove it.
  Responses gain the owner's name, the date and an `overdue` flag (due before today and not ticked). Old callers that send only text behave as before. Adding and changing
  still need TASKS_MANAGE.
- **Ticking:** the person an item is given to can tick it even when the task is not theirs (they still need TASKS_CONTRIBUTE or TASKS_MANAGE to reach the route). Everyone else
  follows the earlier rule (task assignee, task creator, or a manager).
- **Notices:** giving an item to someone tells them (the existing "assigned to you" notice), unless they gave it to themselves. Items are **not** included in the due-soon,
  overdue or daily-digest messages, and not in "My tasks".
- **Web:** each item shows its owner and date (editable by people who can edit the task, read-only otherwise); the add row has an owner and a date picker; the tick box is
  switched off for people who may not tick it.
- Tests: `TasksChecklistRulesTest` (4), `TasksChecklistWiringTest` (6), `ChecklistItemRow.test.tsx` (5). Mutations caught: owner check removed on add, item-owner tick removed,
  overdue ignoring ticks, self-notice skip removed (server); item-owner tick removed, bare null instead of clear flag, tick box left on (web).
- Not run: Maven/Spring tests, a real browser.
- Not built: full subtasks as cards, items in My tasks or alerts, reordering items.

## 0831 — Change several tasks at once

- **Server:** new `POST /api/v1/tasks/bulk` (TASKS_MANAGE). One change for up to 100 tasks: assign (or unassign), set priority, set or clear due date, move to a list
  (placed at the end), or add a tag (kept alongside the tags already there). Each task is changed by running the ordinary single-task update or move, so every
  check, history line and notice is exactly what it would be one at a time (members-only boards, valid assignee, list on the same board, tag limits, assignment notices).
  A task that cannot be changed is reported with a reason and the rest carry on; unexpected errors show only "Could not change this task". Bad requests are a 400 `INVALID_BULK`.
  No migration. Deleting in bulk is deliberately not offered.
- **Web:** a "Select" button on the board toolbar (managers). In select mode clicking a card ticks it, cards cannot be dragged and their menu is hidden. A bar at the
  bottom picks the change and its value, then Apply; the result is shown as one message and any tasks that failed stay selected.
- Tests: `TasksBulkRulesTest` (8), `TasksBulkWiringTest` (5), `BulkBar.test.tsx` (6), `TaskCardSelect.test.tsx` (2). Mutations caught: unassign flag dropped, size limit
  removed, tag merge removed, not-found handling removed, duplicate ids not removed (server); empty owner not turned into "unassign", Apply left on, drag left on
  while selecting (web).
- Not run: Maven/Spring tests, a real browser. The save of many tasks in one request relies on one transaction around the loop; I checked this by reading, not by running.
- Not built: select-all, shift-click ranges, selecting across boards, bulk delete, saved filters.

## 0832 — Saved views (saved filters)

- **Migration `V1370`:** new table `task_saved_filters` (one row per saved view; private to the person who saved it; names unique per person and board ignoring letter case;
  removed with the board). Nothing changes for anyone until they save a view. Run twice on scratch Postgres, with the same-name replace and a second person's own copy checked.
- **API (TASKS_READ, because a view is the person's own setting):** `GET /boards/{id}/filters`, `POST /boards/{id}/filters` (name and filters; saving a name already used replaces it,
  at most 20 views per person per board), `DELETE /boards/{id}/filters/{filterId}`. Only your own rows are listed or deleted, and the board must be one you can open (a members-only board
  you are not in is "not found"). The server stores the filters as small JSON text (up to 2000 characters, must be an object) and does not interpret it.
- **Web:** a "Saved views" drop-down on the board toolbar (applies a view), a delete button when the applied view matches, and "Save view" when filters are set and no saved view matches.
  Search, priority, assignee, overdue and tag are saved; anything the page does not know is ignored when reading a view back.
- Tests: `TasksSavedFilterRulesTest` (3), `TasksSavedFilterWiringTest` (4), `SavedViews.test.tsx` (6). Mutations caught: other-person scope removed from delete and from list,
  replace-on-same-name removed, JSON shape check removed (server); wrong-type tolerance removed, tag dropped on save, save offered for an already-saved view (web).
- Not run: Maven/Spring tests, a real browser.
- Not built: sharing a view with others, a default view per person, views for My tasks, selected view remembered in the page address.

## 0833 — Repeating tasks

Your decisions: the next copy is made **when the task is finished**; it can repeat **every N days, weeks or months**; the copy carries the title, notes, priority, owner and
tags, with the **checklist back to unticked**.

- **Migration `V1371`:** three optional columns on `tasks` (`recurrence_unit`, `recurrence_every`, `recurrence_spawned_at`) and a check that the unit is DAY, WEEK or MONTH and the count 1 to 99
  (added as NOT VALID, so nothing existing is rechecked). Every existing task is left as not repeating. Run twice on scratch Postgres; bad values were rejected.
- **How it works:** set "Repeats every N days/weeks/months" when creating a task or in its details. It needs a due date (a repeating task cannot have its date cleared).
  When the task is finished, by Mark done, by moving it to a done list, or by a bulk move, one new task is created in the board's first list.
  - **Due date of the copy:** the first date in the series, counted from the task's own due date, that is **after today**. Finishing a weekly task three weeks late gives a copy due next week,
    not three overdue copies. A month end stays a month end (31 January, 28 February, 31 March).
  - **Carried over:** title, description, priority, estimate, assignee, linked record, tags, the repeat setting, and the checklist items (unticked, with their owners but no dates).
  - **Not carried over:** comments, time entries, files, watchers.
  - **Once only:** the finished task is marked, so re-opening it and finishing it again makes no second copy. Changing how it repeats (not just saving the same setting) allows one more.
  - History: the new task shows "Created the task"; the finished one shows "Made the next copy of this repeating task" with the due date. The assignee is **not** sent a notice
    for the copy (the usual due-soon alerts apply once it is near); this was left out on purpose to avoid a message wording that names nobody.
- **API:** `recurrenceUnit` and `recurrenceEvery` on create and update, `clearRecurrence` on update, and both on the task response. Old callers that send none behave as before.
  Bad settings are a 400 `INVALID_RECURRENCE`.
- **Web:** a "Repeats" field when creating a task and in the details, a repeat icon on cards, the new history label.
- Tests: `TasksRecurrenceRulesTest` (7), `TasksRecurrenceWiringTest` (6), `RepeatEditor.test.tsx` (6). Mutations caught: spawned guard removed, "after today" rule loosened, due-date
  requirement removed, move-to-done hook removed, month-end clamp changed (server); due-date check removed, 99 limit removed, default count removed (web).
- Not run: Maven/Spring tests, a real browser. The copy is made inside the same transaction as finishing the task, checked by reading, not by running.
- Not built: repeat on a fixed schedule whether or not it was finished, weekdays-only or yearly, an end date or count, editing a series as a whole, stopping a series from the copy.
