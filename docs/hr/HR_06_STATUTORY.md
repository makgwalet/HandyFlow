# HR & Payroll: statutory documents and returns

**Nothing is sent to SARS, the Department of Employment and Labour, the Compensation Fund or any other body.** The module produces working papers and files for a person to review and file. File layouts are produced only where noted, and a produced file is a **test file** unless the person marks it live. None of this is a statement that a filing is correct or accepted.

## 1. Tax years (the figures)

- Figures are national and held as **approved tax-year rules** (tax tables, rebates, thresholds, UIF/SDL settings, medical credits, ETI table).
- A platform administrator enters a year as a **DRAFT** in the admin app ("Payroll tax years"); a **second administrator approves** it; an approved year is **locked in the database** (V1451). Payroll never uses a draft.
- Payroll warns payroll admins from **1 February** if next year is not approved.
- **The 2028 figures are not loaded.** SARS publishes them after the Budget (late February 2027); nothing in the code contains a 2028 figure.
- `StatutoryRulesService` refuses a year with no approved rules.

## 2. EMP201 (monthly employer return working paper)

| State | Meaning |
| --- | --- |
| `DRAFT` | Made by the pay run for the month; later runs of the month join it while it is a draft |
| `SUBMITTED` | Filed on SARS eFiling by a person (needs `PAYROLL_FINALISE`); the payment reference is recorded here |
| `PAID` | Paid in full (recorded by someone with `PAYROLL_FINALISE`) |

A filed return is never changed: a run finalised afterwards gets a return of its own for the same month (`Emp201Merge`). Both steps go to the history of the pay run behind the return. The summary (HTML/PDF) shows PAYE, SDL, UIF, ETI taken off, the amount payable, the due date and where the return stands; it is the employer's working paper, not the SARS return.

## 3. UIF

| Output | Needs | Holds ID numbers | Notes |
| --- | --- | --- | --- |
| UIF worksheet (CSV) beside each EMP201 | Every run behind the return finalised; export right | Yes | One line per person with a check column and a total compared with the EMP201 |
| UIF declaration file | Same, plus the company's UIF reference | Yes | Comma-delimited, in the layout of the Department's published electronic declaration specification (version E03, format U2): a creator record, one record per person, then the employer record with totals. A **TEST** file unless LIVE is chosen; settings and history in `hr_uif_declaration_settings(_history)`. Uses the kept `uif_base` (derives it only for older payslips) |
| UIF parental claim facts | HR | Yes | One download per person: maternity/paternity/parental requests, payslips from finalised runs for 1-24 months (default 12), ID or passport, start date, the company's UIF reference, and a list of what is missing. A **fact sheet, not the Department's form**; no layout, month count or entitlement is assumed |

## 4. COIDA (Compensation Fund) earnings worksheet

On the SARS tab: what each person was paid from 1 March to the last day of February (the chosen year) from finalised and completed pay runs paid in that period; each person's earnings held to the Fund's yearly maximum **given by the caller** (no maximum is held in code); the average number of people paid a month; spreadsheet download with ID/passport. A worksheet, not the return.

## 5. Employment equity

- Each employee can be given an **occupational level** (blank until set, V1456).
- **Workforce profile** (Reports > Workforce): people by level, gender and race with foreign nationals, people not recorded, and people with a disability, as a spreadsheet.
- **Movement worksheet**: joined and left in a period (at most a year) by level, gender and race.
- **Pay worksheet**: annual basic pay by level and by gender/race group (people, highest, lowest, mean, median, whole rand).
- These are worksheets to work from; **not the EEA2/EEA4 forms**; the filed layouts and employment-equity plan are open (`HR_17`). Race and disability are encrypted and need `HR_SENSITIVE_READ`.

## 6. Training report worksheet

For the annual training report and next year's skills plan: who took part in training in a period (at most a year, April to March by default), read from the Training module's tables; people trained and places by level, gender and race, hours and recorded cost. Not the filed form.

## 7. Tax certificates (IRP5 / IT3(a)) and reconciliation

- Built **only from payslips of finalised runs**, so what is certified is what was locked.
- Nothing is issued while anything is wrong with the runs, the EMP201 returns, the employer details or an employee's details; the screen lists what to fix.
- Types: `INTERIM`, `ANNUAL`; forms `IRP5`, `IT3A`; retirement fund types `PENSION`, `PROVIDENT`, `RETIREMENT_ANNUITY`.
- An issued certificate is **never edited**: a corrected one replaces it with a new number. Issue, cancel and release need `PAYROLL_CERTIFICATE_ISSUE`; an employee sees only released certificates under My tax certificates.
- An EasyFile-style CSV export and a check of what it needs are also offered (export right). Employer settings (PAYE reference, retirement fund) are validated (`settingsProblem`). The reconciliation shows totals per employee against the runs and returns.

## 8. Foreign identity and work permits

Expiry reminders (90/60/30/14/7/1 days and on the day), and signals to Legal Compliance for people with an expired permit (critical) or one ending within 30 days.

## 9. What stays with the owner's adviser

Tax-year figures, filing, directive numbers, retirement-fund and UIF references, Compensation Fund maximum, the filed layouts that are not built, and whether any worksheet meets the current form. The module records and calculates from what the company enters and what is approved; it makes no conformity claim.
