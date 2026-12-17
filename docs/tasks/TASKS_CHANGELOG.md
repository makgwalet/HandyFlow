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
