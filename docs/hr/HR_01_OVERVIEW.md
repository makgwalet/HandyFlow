# HR & Payroll module: overview

**Audience:** owner, product, support, new developers. **Status:** describes the module as built after patch 0934. Nothing here is a legal, tax or standards-conformity claim: statutory points need a payroll or labour adviser before relying on them. The module does not claim to be a certified payroll product and has not been declared production-ready merely because the build passes.

## What it is

HR & Payroll is the HandyFlow module for a South African employer's people records and monthly pay. It keeps the employee register, leave and attendance, onboarding, employee relations (discipline, grievances, incapacity), letters, performance, and a controlled monthly payroll that produces payslips, the EMP201 working paper, tax certificates, bank payment files and an optional journal to Accounting.

It is multi-tenant: every row carries a `tenant_id` and every query is limited to the signed-in company.

## What is in it (screens, under `/hr`)

| Group | Screen | What it does |
| --- | --- | --- |
| Overview | Dashboard | Headline counts for the people the viewer may see |
| People | Employees | Register, add/edit, suspend/reinstate, terminate, career, family details, benefits, pay-change requests |
| | Leave | Requests, approvals, balances (a ledger), policy, entitlements, pay rules, shared parental pools |
| | Attendance | Clock in/out, timesheet, register, corrections, schedules, overtime claims |
| | Onboarding | Per-new-employee task list from the company's own template |
| | Employee relations | Cases: disciplinary, grievance, incapacity; evidence; letters; plans |
| | Letters | Templates, merge fields, issue/void, bulk, employee acknowledgement |
| | Performance | Cycles, reviews, goals, 360 feedback, improvement plans |
| | My training / My profile / My pay / My leave / My tax certificates | Self-service for anyone whose login is linked to an employee record |
| | Team training | Manager view of the Training module |
| | Reports | Workforce, time and leave, payroll cost, employee relations, compliance; saved views with reminders |
| Payroll & compliance | Payroll | Pay runs, payslips, adjustments, deductions, recurring earnings, payments, journal |
| | Payroll checks | Run controls, settings and switches, access review, tax year admin status |
| | Tax certificates | IRP5 / IT3(a) and the reconciliation |
| | Compliance | EMP201, UIF/COIDA/equity/training worksheets, work-permit and passport expiry |

Sections are shown only when the person holds a matching right (`moduleSections.ts`, `HR_SECTIONS`).

## What it deliberately is not

- Not a filing system. Nothing is sent to SARS, the UIF system, the Compensation Fund or the Department of Employment and Labour. Documents and files are produced for a person to review and file themselves.
- Not a second general ledger. A finalised pay run can post **one journal** to the Accounting module, and only when the company has turned that on.
- Not a source of statutory figures. Tax tables, rebates, thresholds, the ETI table, the SDL and UIF settings come from approved yearly rules entered by platform administrators. The code holds no tax percentages and no Compensation Fund maximum; the only statutory figures in it are the Basic Conditions of Employment Act leave defaults and the versioned working-time values (earnings threshold, hour limits, overtime multiples), listed in `HR_11` and to be confirmed by a labour adviser.
- Not legal advice. Letter templates, discipline checks and onboarding lists are starting wording and checklists; HR and a labour adviser must read them.
- Not AI-driven. AI features are paused.

## How the module relates to others

| Module | Relationship |
| --- | --- |
| Accounting | One optional journal per finalised pay run (`PayrollJournalService`). Off by default |
| Training | HR reads the Training module's own tables (read only, by SQL) for the training report and "My training" |
| Recruiter | A converted application creates an employee through the same path and starts onboarding |
| Contracting / Guard / Fuel / others | May read only `EmployeeSummary` (who and how to reach) or `EmployeePay` (one number plus frequency); never ID, tax, race, bank or salary details |
| Legal Compliance | HR publishes work-permit / passport expiry signals (`HrComplianceSignalSource`) |
| Payroll Bureau | Separate module for bureaus running other companies' payroll. Both call the same `SarsPayeCalculator` with the approved rules of the tax year |

## Principles the module follows

1. **Off until chosen.** New behaviour is behaviour-preserving or switched off until a person with the right turns it on, with a reason kept in history.
2. **Two people for money.** A pay run is prepared by one person, approved by another, and finalised (locked); one company switch lets one person do both, and the history then says so.
3. **Records are appended, not edited.** Leave movements, pay-run events, deductions, recurring earnings, letters, ER timelines, tax certificates and payslip notes are corrected by new entries or replacements, not edits.
4. **Least data.** Personal and pay data are layered behind separate rights; sensitive columns are encrypted; worksheets that hold ID numbers are never cached or logged.
5. **No silent fallbacks in tax.** A pay run for a year without approved rules is refused, never calculated at zero.
6. **South African time.** Dates that decide anything use `BusinessTime.sastToday()`; scheduled jobs run in `Africa/Johannesburg`.

## Document set

See `HR_00_INDEX.md`.
