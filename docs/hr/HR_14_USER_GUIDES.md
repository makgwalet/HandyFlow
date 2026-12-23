# HR & Payroll: user guides

Short task guides by role. Screens are under **HR & Payroll** in the side navigation; what you see depends on your rights.

## Everyone with a login linked to an employee record

| I want to | Go to | Notes |
| --- | --- | --- |
| See my payslips | My pay | Only issued payslips; PDF download; notes from payroll appear under the payslip |
| See my leave and ask for leave | My leave | Balances, request, cancel while waiting. You cannot approve your own request |
| Check or update my details and next of kin | My profile | Pay and bank changes go through approval |
| Get my tax certificate | My tax certificates | Only released certificates |
| Read or acknowledge a letter | My letters | |
| Clock in and out, see my timesheet, claim overtime | Attendance | Your own record only |
| See and acknowledge my review, write my self-review, propose goals | Performance | |
| See my training | My training | |
| See a case that concerns me | My cases | Only what is shared with you |

## Line managers (people report to you)

| I want to | Notes |
| --- | --- |
| See my team | Employees shows your direct reports' working details only (no pay or personal data) |
| Approve or reject leave | Leave tab; not for yourself |
| Cancel a report's leave | Waiting, upcoming or running leave (a reason is needed once it has started); finished leave needs HR |
| Review my team | Performance: rate and say why; ask for 360 feedback; approve goals; check in on plans |
| Be told about onboarding, leave at risk, goals | Reminders arrive each morning |

## HR officers and managers

- **Add or change an employee**: Employees > Add or open a row. Pay and bank changes are *requests* decided by someone else.
- **Suspend or reinstate**: ask; another HR manager decides.
- **Leave**: capture on someone's behalf, adjust balances (needs `LEAVE_ADJUST`), manage policy, entitlements and pay rules.
- **Onboarding**: tick, waive, finish; add tasks.
- **Letters**: pick a template, check the gaps marked for you to fill, issue (numbered; PDF goes on the file), void if wrong. Bulk issue is limited to 100 at a time.
- **Employee relations**: open a case, record steps in order; a decision-maker (`HR_ER_DECIDE`) gives findings and sanctions; attach evidence; letters from the case.
- **Reports**: open the report, save a view, ask for a reminder.
- **Retention**: anonymise a leaver (needs HR manage and sensitive-read rights) after the company's period.

## Payroll preparer (`PAYROLL_PREPARE`)

1. **Pay run**: Payroll > New pay run (period, pay date, optional pay group) > **Calculate**. Read the points (whole-run box and per person).
2. Enter **bonuses, back pay, recoveries**, **benefits**, **recurring allowances**, **agreed deductions**, **overtime** is picked up from approved claims.
3. If a payslip was wrong: **correction** (back pay or recovery) rather than editing it.
4. Write a **note to one employee** about a payslip if needed.
5. Send the run to the approver (it is waiting as *Prepared*).

## Payroll approver and finaliser

- **Approve** (`PAYROLL_APPROVE`): open the review; blocking errors must be fixed first; you cannot approve your own run (unless the company allowed it). **Send back** needs a reason.
- **Finalise** (`PAYROLL_FINALISE`): locks the run, issues payslips. Then **bank payments**, **EMP201 filing and payment**, **post to Accounting** if switched on.

## Payroll statutory exporter (`PAYROLL_STATUTORY_EXPORT`)

Payslip pack (ZIP), payslip e-mail (if on), UIF worksheet and declaration file, COIDA earnings worksheet, EMP201 summary PDF, tax certificate exports.

## Payroll configurer (`PAYROLL_CONFIGURATION_ADMIN`)

Payroll checks switches (each needs a reason), travel elections, cost centres and pay groups, leave pay rules, retention period, tax certificate employer settings, UIF declaration settings, accounting journal accounts, payslip e-mailing.

## Administrators

- **Unlock sign-in** for a paused person (Settings > Team, needs the edit-user right).
- **Sign-in protection** numbers per company (Settings).
- **Roles**: add HR starting roles; check the user-rights review.
- **Platform administrators**: tax years (draft/approve), "Encrypt existing records".

## Tips that save a support call

- A run will not calculate if its period overlaps another live run or the tax year has no approved rules; the message says which.
- A person missing from the bank file has missing or malformed bank details; the screen lists them.
- A run that shows "waiting overtime claims" will not include them until they are approved.
- Everything that is "never edited" (leave movements, certificates, letters, notes) is corrected by a new entry; that is by design.
