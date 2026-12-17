# Tasks changelog

Owner decisions for round one (2026-12-17): safe fixes first, plus one new permission `TASKS_CONTRIBUTE`.
New boards stay company-wide by default; existing boards are never hidden from anyone. Everything else in the review
(private boards, projects, recurrence, rules, workload, timesheet approval) comes in later rounds, one decision at a time.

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
