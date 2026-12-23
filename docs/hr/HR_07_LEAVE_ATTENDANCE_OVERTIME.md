# HR & Payroll: leave, attendance and overtime

Leave figures follow the Basic Conditions of Employment Act (BCEA) defaults for a five-day week, as coded in `LeaveRules`. They are defaults, not advice: a company's own entitlements override them, and a labour adviser should confirm what applies.

## 1. Leave as a ledger

`hr_leave_ledger` holds dated, **append-only** movements; a balance is their sum (`LeaveService`).

| Movement | Meaning |
| --- | --- |
| `OPENING` | Opening balance when the ledger starts for a person |
| `ACCRUAL` | Earned under the rules (see below) |
| `CARRY_FORWARD` | Annual leave carried into a new year |
| `ADJUSTMENT` | By HR (`LEAVE_ADJUST`) with a reason; also posts parental pool shares and study/parental grants |
| `RESERVED` | Days held for a request waiting for approval |
| `RELEASED` | Reserve given back (rejected or cancelled) |
| `TAKEN` | Approved days |
| `REVERSAL` | Reverses a movement |
| `EXPIRY` | Carried leave that lapsed under the company policy |

### Leave types
`ANNUAL`, `SICK`, `FAMILY_RESPONSIBILITY`, `MATERNITY`, `PATERNITY`, `STUDY`, `PARENTAL`, `UNPAID`. Capped (have a balance): annual, sick, family, study, parental. Maternity, paternity and unpaid have no balance check; study and parental days are **granted by HR** onto the balance.

### Default accrual (until a company or person has its own figure)
- **Annual**: one day for every 17 days worked, 15 working days a year at most.
- **Sick**: 30 days in a 36-month cycle; in the first six months one day for every 26 days worked.
- **Family responsibility**: 3 days a year after four months of service.
- Counting leave days from each person's **work schedule** (instead of Monday to Friday) is a company switch, **off** by default. Open: the work week is not used for accrual pace or the first-six-months sick rule.

### Entitlements (V1455, `LeaveEntitlementService`)
HR managers can give the **company** and a **single employee** their own annual, sick and family days. With nothing set the 15 / 30 / 3 days apply exactly as before. Changes keep a history (`hr_leave_entitlement_history`).

## 2. Requests and approval

1. The employee asks (My leave, or HR on their behalf). Days are **reserved**.
2. Approve/reject: `LEAVE_APPROVE`, `HR_MANAGE`, or the employee's **line manager** (the person they report to). **You cannot decide your own request** unless you are the only approver, which is recorded in the history.
3. Cancel: the employee while waiting; an approver; `LEAVE_ADJUST`; and the **line manager** for a waiting request, approved leave not yet started, and approved leave that has started but not finished (reason required once started). **Finished leave** needs `LEAVE_ADJUST`. No e-mail is sent; the employee is told in the app who cancelled and why (`LeaveCancelRules`).
4. More than two consecutive working days of sick leave **expects a medical certificate** (BCEA s 23; `LeaveRules.certificateExpected`); the screens flag it.

## 3. Leave policy: carry-over and forfeiture (V500, V532, `LeavePolicyRules`)

- A company may set a **carry-over cap** and/or a carry **expiry**; **leave may only be forfeited by agreement** (BCEA s 20(7)), so a cap cannot be saved without naming the agreement, and it applies only to rollovers that have not yet happened.
- Expiry of carried leave is allowed no sooner than 6 months and no later than 24 months (s 20(2)).
- Maximum cap 100 days.
- **At-risk reminders** (`LeaveReminderRules`): 1 Oct, 1 Nov, 1 Dec and 15 Dec, only when the company has a cap that applies to the coming rollover; to employees (days, the limit, "you can book leave"), to each manager (which team members could lose leave), and to administrators (how many people). Messages never name anyone else.

## 4. Leave pay rules (V1452, `LeavePayRuleService`)

A company can set pay for maternity, paternity, study and parental leave: paid in full, not paid, or a percentage of pay. **Off until chosen**: every company stays at full pay. Only chosen rules are stored; changes are kept with who and why, and apply to pay runs calculated afterwards. The pay run lists people on leave paid at less than full.

## 5. Shared parental pool (V1468)

HR can start a pool of days for one family (**the figure is HR's own; no statutory number is held**), share it between **at most two** parents, and press **Put on balance** to post a share as an ordinary dated `PARENTAL` adjustment. A share cannot go below what is already on a balance; a person sits in one **open** pool at a time; closing a pool freezes it; history is locked and each change needs a reason. The pool label must not contain a 13-digit run and should not contain a child's name or ID. The database enforces these limits (`HrSchemaIntegrationTest`, never yet run: needs Docker).

## 6. Leave taken in advance and final pay

At termination `LeaveAdvanceService` finds annual leave taken before it was earned, working out days and amount. Taking it from final pay needs the employee's **written agreement** named and dated (BCEA s 34); otherwise none is deducted.

## 7. Attendance (`AttendanceService`, `AttendanceRules`, V491)

- An employee clocks **themselves** in and out (login linked to the employee). Nobody edits an entry silently: corrections are recorded with who and why (`hr_attendance_log`).
- A **work schedule** (`hr_work_schedules`, per-employee `hr_employee_schedules`) gives ordinary hours; the day-by-day record shows `PRESENT`, `LATE`, `ABSENT`, `ON_LEAVE`, `PUBLIC_HOLIDAY`, `REST_DAY`, `INCOMPLETE`, `PENDING` with late and short minutes.
- Assumptions stated in the code (can be changed): a schedule is the ordinary hours with no shifts across midnight; work beyond scheduled hours on a scheduled day and any work on an unscheduled day is overtime; one punch pair per day has the unpaid break taken off above the meal-interval trigger; several pairs are taken to have the breaks between them; **work on a public holiday is recorded but its pay is not calculated here**.
- `HR_ATTENDANCE_MANAGE` sees everyone and corrects; everyone sees their own timesheet; managers follow their reports.
- The reports read the register only through `AttendanceRegister`, limited to what the viewer may see.

## 8. Overtime (`OvertimeService`, `OvertimeRules`, V492)

1. A claim is **worked out from the attendance record**: 1.5 times for ordinary overtime, 2 times for a Sunday not ordinarily worked, public-holiday work is not worked out.
2. Employees **above the BCEA earnings threshold** are outside the Act's overtime rates, so **no claim is made for them**: the refusal says overtime is paid as their contract says (the threshold is a versioned row in `WorkingTimeRules`, see `HR_11`). Work on a **public holiday** is not paid from here either; HR decides what is due.
3. Statuses: `PENDING`, `APPROVED`, `REJECTED`, `WITHDRAWN`. **You cannot decide your own overtime.** Only a waiting or rejected claim can be withdrawn.
4. Only **approved** claims reach payroll. Once a day's claim is in a pay run the day's time cannot be changed. Claims still waiting when a run is calculated are counted in a warning.
5. The payslip PDF prints a small line ("2 h 30 min at 1.5 times the hourly rate; Sunday work 4 h at 1.5 times...") only when the claims add up to the payslip's overtime amount.
6. Pay already agreed is never changed by a claim.
7. PAYE treats each month's overtime as if it recurred every month (a pay-run warning says so).
