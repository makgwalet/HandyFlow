# HR & Payroll: performance

Rights: `HR_PERF_READ` sees all reviews, goals and plans; `HR_PERF_MANAGE` runs cycles, releases results and manages plans. Employees and managers work from the reporting lines without a permission.

## 1. Review cycles (`PerfCycleService`, V495)

- HR sets up a **cycle** for a period (`DRAFT` → `OPEN` → `CLOSED`) with a due date for the self-review (`self_due`) and for the manager review (`manager_due`), and a switch for 360 feedback (`include_360`).
- Opening creates a **review for every employee who worked in that period**, with their manager as reviewer.
- The cycle can **close only when every review has been released or left out (`EXCLUDED`) with a reason**.

## 2. A review (`PerfReviewService`)

Statuses: `AWAITING_SELF` → `AWAITING_MANAGER` → `SUBMITTED` → `SHARED` → `ACKNOWLEDGED`, or `EXCLUDED` (with a reason). An HR adjustment sets `calibrated` and keeps the calibration reason.

1. The **employee writes a self-review**.
2. The **manager rates and says why**. Ratings use five labels: Unsatisfactory, Needs improvement, Meets expectations, Exceeds expectations, Outstanding.
3. **HR may adjust** the final rating, **with a reason** (calibration), then **releases** the result.
4. The employee **reads it and acknowledges**, with a reply if they wish. Once released the content is fixed.
5. `PerfReviewViews` applies what each person may see: nothing about ratings or comments is put in notifications.

Actions are recorded in `hr_perf_events` (self, manager, reviewer, calibrate, share, ...).

## 3. 360 feedback (`PerfFeedbackService`)

The reviewer or HR asks colleagues (relationship `PEER`, `DIRECT_REPORT`, `OTHER`) about an employee in a review; colleagues answer from their own list of requests. **The employee and the reviewer see only a summary, and only once at least 3 people have replied** (`MIN_REPLIES`), so nobody can be identified.

## 4. Goals (`PerfGoalService`)

An employee **proposes** a goal and the manager approves it, or the manager sets it. Statuses `PROPOSED`, `ACTIVE`, then a closing outcome `ACHIEVED`, `PARTLY_ACHIEVED`, `NOT_ACHIEVED`, or `CANCELLED`. Progress is noted as it happens; the manager closes with how it ended; every step is in the goal's history. Reminders: goals past their date and goals waiting for approval (the goal reminder goes to the employee's manager).

## 5. Improvement plans (`PerfPlanService`)

A plan (optionally linked to a review or an incapacity case) states the shortfall, the standard required, the support the company will give and the time allowed. States `DRAFT` → `ACTIVE` → `MET`, `NOT_MET` or `CANCELLED`. **HR tells the employee** (which records the date), the manager **checks in** as it runs (`ON_TRACK`, `AT_RISK`, `OFF_TRACK`), a plan can be **extended**, and HR closes it. A plan that gives less than the company's minimum review period for incapacity is flagged (`ErPolicy.minReviewDays`).

## 6. Notifications and reminders

`PerfNotifier` says whose turn it is and nothing about ratings or comments; failure to notify never stops the step. `PerfReminderService` (07:45 SAST): an employee who has not written a self-review is told the day after it was due, then weekly; a reviewer gets **one message per cycle** saying how many of their reviews are waiting.

## 7. What performance does **not** do

No automatic link to pay, bonus or dismissal; any pay consequence is a separate payroll step by a person. No AI scoring (AI is paused). No legal claim.
