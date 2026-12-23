# HR & Payroll: administrator set-up guide

For the person who switches a company on. Do these in order; each step says who may do it. Nothing here is advice: where a choice affects tax or labour law, take it to your payroll or labour adviser first.

## A. Platform (once per installation)

1. **Secrets.** Set `ENCRYPTION_KEY` (32 bytes, base64) in the secrets store. Back it up separately from the database. Never commit it.
2. **Database.** Flyway applies migrations on start (HR tables V22 onward; latest HR-related V1472).
3. **Tax year.** A platform administrator opens *Payroll tax years* in the admin app, enters the current year **as a draft**, a **second** administrator approves it. Check next year's outlook: payroll warns from 1 February if the next year is not approved. **The 2028 figures cannot be entered until SARS publishes them** (expected after the February 2027 Budget).
4. **Optional server settings** (see `HR_11`): sign-in lockout numbers; pay-run write batching (leave at 0 until a large run has been timed).
5. **Encrypt existing data.** After a database backup, a platform administrator runs *Encrypt existing records* (safe to repeat).
6. **A second `SUPERADMIN`** before 1 February, so a tax year can be approved by someone other than its author.

## B. Company: people and rights

1. **Roles.** A role admin adds the starting roles they want from the six templates (HR team lead, HR officer, HR manager, Payroll preparer, approver, finaliser), or builds their own. Nobody receives a role automatically.
2. **Grant payroll permissions before 31 December 2026** (`PAYROLL_READ`, `_PREPARE`, `_APPROVE`, `_FINALISE`, `_STATUTORY_EXPORT`, `_CONFIGURATION_ADMIN`, `PAYROLL_CERTIFICATE_ISSUE`). Open *Payroll checks* to see which roles lose access when the legacy permissions end.
3. **Review the "roles that no longer reach HR" panel** (roles that relied on `USER_READ` / `USER_UPDATE`). Grant `HR_READ`, `HR_MANAGE` and the others on purpose.
4. **Separate duties.** At least two people with payroll rights (prepare vs approve/finalise). Leave "let one person prepare and approve" off unless the company is a one-person payroll.
5. **Link logins to employees** so staff can use My pay, My leave and so on (set on the employee record). Staff without a login can be invited to the employee portal.

## C. Company: employer details and statutory settings

1. **Employer details** for payslips, EMP201 and certificates: legal name, address, PAYE/UIF/SDL references, logo (`EmployerDetails`; PAYE reference and retirement fund checked by `settingsProblem`).
2. **Payroll checks tab**: tax method, ETI on/off, SDL base, the nominated bank account and branch, second check on bank files. Each change asks for a reason. See `HR_11`.
3. **Leave**: company entitlements (or leave the defaults), whether to count leave days by work schedule, carry-over cap and expiry **with the agreement named**, and pay rules for maternity/paternity/study/parental leave.
4. **Employee relations policy** (`HR_ER_DECIDE`): notice hours, warning validity, appeal days, grievance response days, minimum review days. Take advice on the figures.
5. **Letters**: read and adjust the standard templates before using them.
6. **Onboarding list**: adjust the task list (copied from the standard list on first use).
7. **Retention period** for people who have left (none by default).
8. **Cost centres and pay groups** if the company uses them; assign people.
9. **Accounting journal** (optional): turn on, give an account for every line, optional cost-centre accounts.
10. **Payslip e-mailing** (optional): turn on only after testing with a test mailbox. (Open decision H2: delivery default.)

## D. Employees

1. Add employees (one at a time, or from drafts). Give each a **pay frequency** (monthly runs only for now), **manager**, **cost centre/pay group** if used, **medical scheme membership** if any, **travel election** if the person has a travel allowance, **occupational level** for equity reporting.
2. Set opening **leave balances** (opening movements) and any HR-granted study or parental days.
3. Enter **recurring allowances**, **taxable benefits** and **agreed deductions** (consent or order named; attach the signed document).
4. Check onboarding for each new employee.

## E. First pay run (practice company first)

1. Create a run for the month (no overlap), calculate, read **every point** on the run and per person.
2. A different person approves, then finalises. Look at one payslip PDF with overtime and one without.
3. Create the bank file; check the people left out for bad bank details; confirm paid when the bank accepts it.
4. Open the EMP201 for the month, file it yourself on eFiling, record the payment reference, then record it as paid.
5. If the journal is on, post it and check the Accounting entry.

## F. Calendar of recurring work

| When | Task |
| --- | --- |
| Every month | Pay run → approve → finalise → payslips → bank file → EMP201 filing (by the due date shown) → record payment → journal |
| Monthly | UIF declaration file (test, then live once the Department's layout is confirmed with them) |
| February | Check next tax year outlook; after the Budget wait for SARS tables before entering the new year |
| 1 March - end Feb (year) | COIDA earnings worksheet for the Return of Earnings |
| End of tax year | Tax certificate reconciliation → issue → release to employees |
| April | Employment-equity and training worksheets for the period; WSP/ATR work is outside the module |
| 1 Oct - 15 Dec | Leave at-risk reminders go out automatically |
| Yearly | Add the new BCEA working-time row (`WorkingTimeRules`) when the threshold changes; review ER policy, leave policy, retention |
