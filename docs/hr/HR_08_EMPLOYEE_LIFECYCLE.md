# HR & Payroll: the employee lifecycle

## 1. Hiring and registration

- **Add an employee**: Employees > Add (`/hr/employees/new`, `EmployeeRegistrationPage`), `HR_MANAGE`. A draft can be saved while the form is half done (`EmployeeDraftService`): **nobody else's drafts are ever visible**; sensitive draft values are stored encrypted. Validation sentences come from `EmployeeRules` (ID number, tax number, dates, bank details, pay frequency).
- **Employee number** is generated per company (`EmployeeNumberGenerator`).
- **Recruiter conversion**: a converted application creates an employee the same way; `EmployeeCreatedEvent` then starts onboarding in its own transaction.
- **Foreign nationals**: passport and work permit fields (`ForeignIdentityFields`), expiry reminders.
- Pay frequency: monthly runs today; weekly and fortnightly are refused by the run until pay groups exist (`HR_17`). "Bi-weekly" is stored as fortnightly.
- **Duplicate ID check** uses a keyed hash (the ID number is encrypted).

## 2. Onboarding (`OnboardingService`, V490)

Every new employee gets one, built from the company's **own task list** (the standard list is copied the first time). Categories: `CONTRACT`, `DOCUMENTS`, `PAYROLL`, `COMPLIANCE`, `ACCESS`, `INDUCTION`. Some tasks are **checked, not ticked**, because they depend on the record: `ID_NUMBER`, `TAX_NUMBER`, `BANK_DETAILS`, `SALARY`, `MANAGER`, `LOGIN`, `EMERGENCY_CONTACT`. Tasks are anchored to `START` or `PROBATION_END`. Task states `OPEN`, `DONE`, `WAIVED`; onboarding `IN_PROGRESS`, `COMPLETE`, `CANCELLED`. `HR_ONBOARDING_MANAGE` edits the list, ticks, waives and finishes. An unfinished checklist is information; it never blocks payroll. Overdue-task reminder: the day after due, then every seventh day while open and required; sent to the assignee, else the new employee's manager, else administrators.

## 3. Changing an employee

| Change | Route |
| --- | --- |
| Working details (title, department, manager, contact) | Edit, `HR_MANAGE` |
| Salary, allowances, bank details | **Request** (`HR_COMPENSATION_MANAGE`) → decision by someone else (`HR_COMPENSATION_APPROVE`) → effective date; the employee row is untouched until the date; payroll applies due changes just before calculating |
| Suspend / reinstate | Asked by one HR manager, decided by another; where nobody else holds `HR_MANAGE` it is applied and recorded as an audited sole-approver exception |
| Reporting line | Set manager (`HR_MANAGE`); reporting lines drive line-manager rights |
| Medical scheme | Memberships with effective dates (`MedicalSchemeService`); the credit comes from the people covered in the pay period |
| Taxable benefits | `BenefitService` (prepare right); each line says who added it and why; never edited, only ended |
| Next of kin, dependants | HR (sensitive read) or the employee's own "mine" calls; the audit says a change was made, never the values |
| Cost centre, pay group | Payroll configurers, with a reason in an uneditable history |
| Travel allowance election | See `HR_05` |
| Occupational level | Equity profile screen; blank until set |

Every change is traced in `hr_employee_audit` (field names and actions only) and the **career timeline** (`hr_career_events`): pay-related lines are visible only to those who may see pay; earlier jobs and promotions can be added by hand and a hand entry removed (the removal is soft: `removed_at`).

## 4. Employee self-service

`My profile` (own details and relatives), `My pay`, `My leave`, `My tax certificates`, `My letters`, `My training`, `My cases` (ER). The person is found from the login; leavers get no access. Staff without a login use the **employee portal** by invitation.

## 5. Letters and documents (`LetterService`, V494)

- **Templates** (`HR_LETTER_MANAGE`) per category `EMPLOYMENT`, `DISCIPLINARY`, `GRIEVANCE`, `INCAPACITY`, `GENERAL`, with merge fields written `{{employee.name}}` (employee, company, case, hearing, outcome, warning, appeal, suspension and manual fields). A field with nothing to show is **left out and marked as a gap** for HR to fill in. Compensation, ID and tax numbers are not merge fields.
- **Standard letters** (`LetterDefaults`) are starting wording, **not legal advice**; HR and a labour adviser must read them; a company's own edits are kept; "Restore the standard" is available.
- **Letters** (`HR_LETTER_ISSUE`): draft → issued (numbered, PDF kept on the employee's file) → void. Bulk prepare (up to 200) and bulk issue (up to 100). The letterhead shows the company's name, address and contact lines and its logo when usable.
- **Acknowledgement**: when the letter asks for it the employee acknowledges receipt; unacknowledged letters trigger a reminder naming only the letter number and date.

## 6. Termination

- **Request** with reason and dates (`hr_termination_requests`); a **dismissal decision** in ER does not end employment by itself: `ErTerminationService` ends it on purpose by someone who may decide, once the employee has been told and no appeal is waiting.
- **Notice pay**, **severance**, **leave advance** and the **final pay run** are described in `HR_05`; the final run pays up to the last day and warns about last pay.
- **Retention**: after the company's chosen period a manual step anonymises identity details; payslips, runs and issued certificates are untouched. No period set → nobody is anonymised.

## 7. Reports (`ReportService`, V496, V531, V542)

Workforce (gender, race and disability cuts need `HR_SENSITIVE_READ`), time and leave, payroll cost (needs a compensation right), employee relations (needs an ER right), compliance (permits). Reports are read-only and built from the other HR modules. A person can **save a view** and ask for a reminder; saved reports belong to one person (nobody lists, opens or deletes another's), can be shared with chosen people, and a reminder says a report is ready and for which dates, **never what it shows**. The scheduler sends them at 07:00 SAST.
