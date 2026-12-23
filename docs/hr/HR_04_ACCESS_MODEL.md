# HR & Payroll: access model

Every endpoint's right is listed in `reference/HR_API_REFERENCE.md` (generated, 365 endpoints). This document explains the permissions and how they combine.

## HR permissions

| Permission | Meaning |
| --- | --- |
| `HR_READ` | View employees and leave requests |
| `HR_MANAGE` | Create and manage employees (and most HR admin calls: see the API reference) |
| `HR_TEAM_READ` | View the working details of your own team |
| `HR_SENSITIVE_READ` | ID, tax number, date of birth, gender, race, disability, emergency contacts; equity worksheets |
| `HR_COMPENSATION_READ` | Salary, allowances, masked bank details |
| `HR_COMPENSATION_MANAGE` | Ask for changes to salary, allowances and bank details |
| `HR_COMPENSATION_APPROVE` | Approve or reject those changes |
| `HR_ATTENDANCE_MANAGE` | See everyone's attendance, correct or add entries, manage work schedules |
| `HR_OVERTIME_APPROVE` | Approve or reject overtime claims |
| `HR_ONBOARDING_MANAGE` | Manage onboarding: task list, ticking, waiving, finishing |
| `HR_ER_READ` / `HR_ER_MANAGE` / `HR_ER_DECIDE` | See cases / open and run cases / make findings, give sanctions, decide grievances and appeals |
| `HR_LETTER_READ` / `_MANAGE` / `_ISSUE` | See letters / change templates / prepare, issue and void letters |
| `HR_PERF_READ` / `HR_PERF_MANAGE` | See all reviews, goals and plans / run cycles, release results, manage plans |
| `HR_REPORT_READ` | Open the HR reports (further limited per report, see below) |
| `LEAVE_APPROVE`, `LEAVE_ADJUST` | Approve leave; adjust balances and cancel finished leave |

`USER_READ` and `USER_UPDATE` **no longer open HR** (patch 0868). Roles that only had them are listed live for HR managers and role admins on the user-rights review; nothing is granted automatically.

## Payroll permissions

| Permission | Meaning |
| --- | --- |
| `PAYROLL_READ` | View pay runs |
| `PAYROLL_PREPARE` | Calculate and recalculate pay runs; enter pay items, deductions, recurring earnings, benefits |
| `PAYROLL_APPROVE` | Approve or send back a calculated run |
| `PAYROLL_FINALISE` | Finalise and lock an approved run; post the journal |
| `PAYROLL_BANK_FILE_GENERATE` | Described as "generate the bank payment file"; **note:** the bank payment endpoints currently check `PAYROLL_FINALISE`, so this permission does not by itself open them |
| `PAYROLL_STATUTORY_EXPORT` | EMP201 and other statutory documents, worksheets, payslip pack and e-mail |
| `PAYROLL_CONFIGURATION_ADMIN` | Change payroll settings and switches; see the payroll access review |
| `PAYROLL_CERTIFICATE_ISSUE` | Issue, cancel and release tax certificates (IRP5 / IT3(a)) |

`PayrollAccess` maps these to the questions the endpoints ask: `canRead`, `canPrepare`, `canApprove`, `canFinalise`, `canExport`, `canConfigure`, `canReview`.

### The 31 December 2026 cut-off

Until 31 Dec 2026 (South African date) the old `PAYROLL_RUN` and `USER_UPDATE` still count for reading and preparing, and `PAYROLL_READ`/`PAYROLL_RUN` for export. After that only the `PAYROLL_*` permissions count. Payroll admins see a live list of roles that **lose** access (`losesWhenLegacyEnds`) on Payroll checks. **Owner action before 31 Dec:** grant the payroll permissions to the roles that need them.

## Who sees what without a permission

| Person | Gets |
| --- | --- |
| Any signed-in person linked to an employee | My pay (issued payslips), My leave, My profile, My letters, My tax certificates, My training, own relatives, own clock in/out and timesheet |
| A person with people reporting to them (`@hrManagerAccess.isManager`) | Those people's working details; list (finished leave too), approve or reject their leave, seeing dates, type, days and outcome but not the employee's own reason for sick, family responsibility or maternity leave or for any finished leave (0957); cancel their waiting, upcoming or running leave (a reason once started; finished leave needs `LEAVE_ADJUST`); no pay or personal data |

Line-manager rights follow the reporting lines (`manager_id`), not a permission.

## "Signed in only" endpoints

Of 365 endpoints, about 60 accept any signed-in person and the service decides (mostly the "My ..." calls and manager-follows-reports calls). A test pins the named list (44 after 0871; 28 others now declare their right on the endpoint, patch 0899+) so a new one fails the build until added on purpose. Each needs a person-by-person review that is still open.

## Starting roles (`HrRoleTemplates`)

Six templates a **role admin** can add one at a time (off until chosen; nobody is given the role): HR team lead, HR officer, HR manager, Payroll preparer, Payroll approver, Payroll finaliser. A template is only a list of permissions; after adding it is an ordinary role the company can rename or edit.

## Report audiences (`ReportService`, `ReportAudience`)

Gender, race and disability cuts need `HR_SENSITIVE_READ`; payroll cost needs a compensation right; employee relations needs an ER right; others follow `HR_REPORT_READ`. Audiences are always limited to the company and active users.

## Segregation of duties summary

| Action | Not allowed for the same person |
| --- | --- |
| Pay run | Prepare and approve; prepare and finalise (unless the company switch allows it; the history then records it) |
| Pay/bank change | Request and approve |
| Suspend/reinstate | Ask and decide. Where nobody else holds `HR_MANAGE`, applied and recorded as an audited sole-approver exception |
| Bonus / back pay | Entered for oneself |
| Leave | Decide your own request (refused unless you are the only approver, then recorded); case work about oneself (ER) |
| Overtime | Approve own claim |
| Tax year | Enter and approve (second platform administrator; owner must have a second `SUPERADMIN` before 1 Feb) |
