# HR & Payroll: scheduled jobs and notifications

All jobs run daily in **Africa/Johannesburg**, take the platform's database lease (`SchedulerLease.runExclusively`, 30 minutes) so only one server runs each, and respect `app.notifications.enabled`. Reminders are claimed through `ReminderLedger` (an atomic insert) so a repeat run or a second server stays quiet; claims are released if sending fails; the ledger is purged after two weeks.

| Time (SAST) | Job (lease name) | What it does | Who is told |
| --- | --- | --- | --- |
| 03:20 | `hr-reminder-ledger-purge` | Forgets reminders older than two weeks | nobody |
| 07:00 | `hr-saved-reports` | Saved-report reminders ("ready, for which dates", never what it shows) | The person who saved the report |
| 07:30 | `hr-onboarding-reminders` | Onboarding tasks past due: the day after, then every 7th day while open and required | Assignee, else the new employee's manager, else administrators |
| 07:40 | `hr-foreign-id-reminders` | Work permits and passports at 90, 60, 30, 14, 7, 1 days and on the day; then overdue | Administrators (one daily list); the employee for their own |
| 07:45 | `hr-perf-reminders` | Self-review not written (the day after due, then weekly); reviewer count per cycle | Employee; reviewer |
| 07:50 | `hr-leave-reminders` | 1 Oct, 1 Nov, 1 Dec, 15 Dec: annual leave above the company's cap will be forfeited at rollover | Employees; their managers; administrators (count) |
| 07:55 | `hr-er-reminders` | ER step due tomorrow, or late the day after | Case owner, else administrators |
| 08:00 | `hr-work-reminders` | Unacknowledged letters; goals past their date; goals waiting for approval | Employee (letter number and date only); manager (goal proposals) |

Messages say whose turn it is and the date or count; they never carry ratings, comments, case details, pay or identity numbers.

## Running a job by hand

There is no manual trigger endpoint. To test, set the clock in a test, or call the service's sweep from a test (see the `*Reminder*Test` files).

## Failure behaviour

A notification that cannot be sent is logged and never stops the step that caused it (`PerfNotifier`). A job that crashes releases the lease after its 30 minutes; the next day's run covers the dates again because the rules compute from the date, not from "since last run".
