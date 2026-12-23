# HR & Payroll: operations runbook

For whoever supports the module. Nothing here changes tax or labour rules; escalate those to the company's adviser.

## 1. Monthly payroll checklist

1. All overtime claims for the period decided; pending pay/bank changes approved (they apply just before calculation if their date has come).
2. Leave captured; new starters and leavers recorded with dates; open pay items entered.
3. Create and **Calculate**. Read the whole-run points, then each person's points.
4. Different person **approves** (fix any blocking errors first).
5. **Finalise** (locks).
6. Payslips: check one PDF; pack/e-mail if on.
7. **Bank file** → send to the bank → **confirm paid** / record returns.
8. **EMP201**: summary, file on eFiling, record the reference, record paid.
9. **Journal** to Accounting (if on).
10. UIF worksheet / declaration file (test unless the live layout is confirmed).

## 2. Troubleshooting

| Symptom | Likely cause | What to do |
| --- | --- | --- |
| "Overlaps another pay run" | A non-cancelled run covers some of the same days | Cancel the draft (only drafts can be cancelled; send back first) or limit the new run to a different pay group |
| Run refuses weekly/fortnightly employees | Run is monthly only; names the people | Change the employee's frequency or wait for pay groups with their own frequency (open item) |
| Run will not calculate: no rules for the year | Tax year not approved | Platform admin enters and a second admin approves the year (HR_13); never calculate with another year |
| Warning "labelled tax year X but pay date falls in Y" | Wrong label | Correct the label (`PayRunTaxYearService`); it does not recalculate |
| "The person who calculated a run cannot approve it" | Segregation of duties | Another approver, or (company decision) allow one person in Payroll checks |
| Cannot approve: "errors that must be fixed" | Blocking exceptions | Open the review; fix each, recalculate |
| Overtime missing from payslip | Claim still waiting, or employee above the BCEA threshold, or holiday work | Approve claims before the run; see HR_07 |
| Person missing from bank file | Missing or malformed bank details | Update through a bank-change request (second person approves) then make up payments again |
| Deduction not (fully) taken | Net pay not enough | It stays owing; next run takes it by priority |
| Tax certificate cannot be issued | A run, return, employer or employee detail is wrong | Read the list on the screen and fix each |
| UIF declaration unavailable | A run behind the EMP201 is not finalised, or the UIF reference is missing | Finalise runs; set the reference |
| Employee cannot see a payslip | Run not finalised, or login not linked to the employee, or employee has left | Finalise; link login |
| "My pay" empty for a leaver | By design | Leavers get no self-service access |
| Reminder not received | `app.notifications.enabled` off; no e-mail address; job not yet run today | Check settings; see HR_12 |
| Two reminder e-mails | Should not happen (ledger) | Check the ledger claim table and server clocks |
| Sign-in "paused" | Lockout on | Wait for it to end, or an admin presses *Unlock sign-in* |
| Cannot read ID numbers | Needs `HR_SENSITIVE_READ` | Grant deliberately |
| Encrypted values unreadable after a key change | Key replaced without migration | Restore the previous key; never rotate without a migration |

## 3. Incidents

| Incident | First steps |
| --- | --- |
| Wrong payslip issued | Do **not** edit it. Create a correction (back pay or recovery) linked to the payslip; the next run pays or recovers it; tell the employee with a payslip note |
| Pay run finalised in error | A finalised run is locked. Corrections are made through correction items on the next run; take advice before anything else. Do not edit the database |
| Wrong bank details paid | Mark the payment returned with a reason if the bank bounces it; repaying is done outside the file |
| Suspected data leak of a worksheet | These files are served `no-store` and never logged; rotate access, review the export history (the bank-file and pack generation are recorded), tell the owner |
| Key exposure | Treat as a data incident; plan a key migration (never a plain replacement) |
| Scheduler not running | Check the lease name in HR_12; a crashed job's lease expires after 30 minutes |
| Sole approver exception used | Review the audited entry; make sure a second HR manager exists |

## 4. Backups and restore

- Back up the database and, separately, the encryption key. A restored database needs the key it was encrypted with.
- Restored data needs the migrations to be at the same level; never skip Flyway.
- Uploaded files (evidence, letters, deduction consent files, payslip PDFs) are in the document store configured in `application.yaml`; back it up with the database so references match.

## 5. Year-end

1. Confirm all runs for the tax year are finalised and EMP201s paid.
2. Run the tax certificate **reconciliation**; fix what it lists.
3. Issue certificates (`PAYROLL_CERTIFICATE_ISSUE`), check a sample, **release** them to employees.
4. COIDA worksheet: choose the 1 March - end February year; type the Fund's maximum yourself.
5. Employment equity and training worksheets for the period.
6. Leave: check carry-over policy before the rollover; reminders start 1 October.
7. Enter the new tax year once SARS publishes it (two administrators).
8. Add the new BCEA working-time row if the threshold changed.

## 6. Monitoring and logs

- Pay run history (`hr_pay_run_events`), employee audit, settings histories, the access audit are the audit trails (no personal values inside).
- Logs never hold encrypted or plain sensitive values; the sign-in pause log line carries only the company id and minutes.
- Scheduler logs are per lease name (`hr-*`).

## 7. Safe ways to test

Use a practice company: same screens, no effect on a real one. Do not seed or edit production tables by hand. When testing the e-mail, use a test mailbox, and the UIF declaration file as TEST.
