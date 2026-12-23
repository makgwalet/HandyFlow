# HR & Payroll: payroll

Scope: the monthly pay run from set-up to payment. Statutory returns and certificates are in `HR_06_STATUTORY.md`. Nothing here is tax advice; the figures come from the approved tax-year rules.

## 1. Pay run lifecycle

| State | Meaning | Who moves it on | Notes |
| --- | --- | --- | --- |
| `DRAFT` | Created, not calculated, or sent back | `PAYROLL_PREPARE` creates and calculates | Only state in which a run can be **cancelled** (reason required) |
| `PROCESSING` | Being calculated | system | |
| `PREPARED` | Calculated, waiting for a second person | `PAYROLL_APPROVE` approves or sends back | Recalculation allowed here |
| `APPROVED` | Checked | `PAYROLL_FINALISE` finalises, or sends back (reason required) | Cannot approve while the run has blocking errors |
| `FINALISED` | Locked; payslips issued to employees | | Never recalculated; corrections are new items on a later run |
| `CANCELLED` | Abandoned draft | | Does not count towards the overlap rule |
| `COMPLETED` | Legacy: runs made before approval existed | | Stays visible to employees; may still be approved and finalised; never recalculated |

Rules (`PayRunWorkflowRules`, pure): the person who calculated a run cannot approve or finalise it **unless** the company switch "allow one person to prepare and approve" is on; the history then records that the same person did both. Issued payslips are never rewritten.

Every step is written to `hr_pay_run_events` (who, from/to state, note). The run keeps the points ("warnings") from its last calculation (V1450), and from V1470 the points about one person are kept with that person.

## 2. Creating a run

- Period start <= end; pay date not before the period starts.
- **Overlap refused** (0867): a second non-cancelled run for an overlapping period is refused by the app and by a database trigger (V1450) for any other route. Old overlapping runs are left alone. Two runs for the same days may exist only when limited to **different pay groups**.
- **Frequency**: the run refuses weekly, fortnightly or unknown pay frequency and names the employees. (The employee screens now offer "Fortnightly" and the server maps any bi-weekly value to fortnightly.) Pay groups limit a run to their members; weekly pay runs themselves are still open (`HR_17`).
- **Tax year label**: a run labelled one tax year whose pay date falls in another gets a warning; `PayRunTaxYearService` can correct the **label** only, never recalculating, with an event holding old and new values.

## 3. What a calculation does (`PayrollService`, in order of the points it raises)

1. Applies **due pay and bank changes** that have reached their effective date.
2. Finds the **statutory rules** of the pay date's tax year (`StatutoryRulesService`). With none approved the run is refused: no fallback to another year, no zero tax.
3. For each active employee in scope (or pay group): days paid and **proration** for joiners and leavers; unpaid leave and leave paid at less than full (company leave pay rules) are deducted and listed.
4. Adds **overtime** from approved claims worked in the period (claims still waiting are not included and counted in a warning); adds **bonus, back pay, notice pay, severance** from open pay items dated up to the period end; items for people not on the run stay open.
5. Adds **recurring taxable earnings** (regular allowances) shared by days paid in a part month; they count as pay for PAYE, UIF and SDL and show as "Other earnings".
6. Adds **taxable benefits** (employer medical, retirement, other fringe) per employee; the taxable value is typed by staff.
7. Works **pension and medical aid** deductions, prorated for days employed (employer fringe amounts are not prorated: open); medical scheme tax credit from the memberships covering the period, with a warning when none is on record.
8. Works **PAYE** with `SarsPayeCalculator` using the approved tax tables and rebates: periodic method by default, or the **averaging** method when the company chose it (year to date annualised, minus what was already paid). Travel allowance is taxed on the person's own election when set, otherwise on the tax year's share. Severance is paid outside monthly PAYE with the tax SARS directed. Incentive months are looked up once for the company.
9. Works **UIF** (employee and employer, with the monthly ceiling from the rules; the base is kept on the payslip as `uif_base`) and **SDL** (on pay by default; with the company switch "SDL wide base" on, on pay plus taxable benefits and travel).
10. **ETI** (employment tax incentive): when the company switch is on and the tax year has an ETI table for the pay date, the amount is worked per qualifying person; it reduces PAYE **on the EMP201**, not the employee's pay. Months used elsewhere and "cannot qualify" reasons are per-employee facts (`EtiService`).
11. Takes **recoveries** (after tax) and **agreed deductions** (after tax; loans, union dues, attachment orders, staff purchases, other) in priority order. A deduction that net pay cannot bear is taken in part or skipped and **stays owing**; it never makes pay negative.
12. Saves payslips (one row at a time by default; with `handyflow.hr.payrun-batch-size` 2-200 the writes are grouped) and keeps each person's cost centre as at the calculation.
13. Merges the run into the month's **EMP201** while that return is still a draft.

The calculation is the same for every company size; patch 0888 asks the database for year-to-date, averaging-method and incentive data once per company instead of per payslip, with the same conditions as the old queries.

## 4. Controls around a run (Payroll checks)

- **Review** list: blocking errors versus warnings; approval refused while errors exist.
- **Impact** view: what changed against the last run (`PayrollImpactService`).
- Settings (`PAYROLL_CONFIGURATION_ADMIN`, each change with a reason kept in history): allow one person to prepare and approve; bank-file second check; the nominated bank account and branch; tax method (periodic/averaging); ETI on/off; SDL wide base; payslip e-mailing; travel elections; payroll journal; leave pay rules.
- **Access review**: roles that lose access on 31 Dec 2026 (`hr_payroll_access_review`).

## 5. Pay items and corrections

| Item | Where | Rules |
| --- | --- | --- |
| Bonus, back pay | Pay adjustments | Entered by preparers, never for oneself; open items up to the period end are taken by the next run |
| Recovery | Pay adjustments | Taken from net pay after tax |
| Notice pay | `NoticePayService` | Days required/given/short worked out and the amount offered; ordinary pay item `NOTICE_PAY` dated on the last day; paid and taxed as an annual payment by the final run |
| Severance | `SeveranceService` | Years served and the BCEA minimum shown; item `SEVERANCE` with the SARS directive number and tax asked for |
| Leave taken in advance | `LeaveAdvanceService` | Days and amount worked out; taking it from final pay needs the employee's **written agreement** named and dated (BCEA section 34) |
| Payslip correction | `PayCorrectionService` | A wrongly issued payslip is never touched: a linked back-pay or recovery item is paid or taken by the next run, with an event on the run |
| Agreed deduction | `DeductionService` | Consent or order must be named; paused, resumed or cancelled with a reason; every step kept; the signed document is restricted evidence |
| Recurring earning | `RecurringEarningService` | Paused, resumed or cancelled, never deleted |
| Travel allowance election | `TravelElectionService` | Own taxable percent set by a payroll configurer with a reason; blank means the tax year's share; the system supplies no percentage |

## 6. After finalising

| Step | Right | Notes |
| --- | --- | --- |
| Payslips visible to employees | automatic | Only issued payslips (finalised, or legacy COMPLETED) |
| Payslip PDF | Payroll read, compensation access, or the employee themselves (the endpoint accepts any signed-in person and the service decides; employees see only issued payslips) | |
| Pack of all payslips (ZIP) | `PAYROLL_STATUTORY_EXPORT` | The pack holds sensitive data: not cached, not logged |
| Payslip e-mail | `PAYROLL_STATUTORY_EXPORT` | **Off until a configurer turns it on**; batches of 100; people already sent to are skipped; the log holds the masked address and outcome, never a mail-server error |
| Payslip notes to one employee | `PAYROLL_PREPARE` | Visible to the employee once the run is issued; withdrawn, never edited |
| Bank payment file | `PAYROLL_FINALISE` (the endpoints check the finalise right; the separate `PAYROLL_BANK_FILE_GENERATE` permission exists but is not what they test) | Payments are made up from payslips; employees with missing or malformed bank details are left out and listed; layout is a column mapping, **not any one bank's own layout**; generation is recorded in history; only the last 4 digits are shown on screen. Optional second check: confirming the bank accepted the file needs a different person |
| Bank results | | `PENDING`, `PAID`, `RETURNED` (with reason); a bank return file can be previewed then applied (rows that do not match are left alone) |
| Journal to Accounting | `PAYROLL_FINALISE` | Off by default; needs an account for every line; one journal per run, repeat press returns the same journal; lines: earnings, employer UIF and SDL, PAYE, UIF, SDL, other deductions, ETI relief, net pay; cost centres with their own salaries/UIF/SDL accounts get their own lines; no second ledger is kept |
| EMP201, UIF, COIDA, tax certificates | see `HR_06` | |

## 7. Cost centres and pay groups

Nobody has either until configurers set them. Each person has one of each, with a reason in a history that cannot be edited. A run limited to a pay group pays only its members. See `CostingService` and `PayRunCostPanel`.

## 8. Known behaviour worth knowing

- A pay run with the SDL wide base switched on changes SDL only; UIF and PAYE are unchanged.
- Unpaid leave does not reduce pension or medical aid.
- The EMP201 prints no fixed rate: SDL comes from the run.
- A 2028 tax year cannot be calculated until the figures are entered and approved (see `HR_13`).
