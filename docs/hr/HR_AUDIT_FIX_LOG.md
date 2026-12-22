# HR and Payroll audit: fix log

Source: "HR and Payroll Module Audit", 7 Dec 2026 (branch `feat/theme-token-phase0`, commit `a89f28d5`).
This file tracks which audit items are done, in which patch, and what is still open. Nothing here is a legal, tax or
standards-conformity claim: tax and labour points still need a payroll or labour adviser before release.

Owner decisions so far (21 Dec 2026): payroll safety block first; a pay run **refuses** weekly or fortnightly employees until
pay groups exist, and names them; a second run for an overlapping period is **refused**; the 31 Dec access cut-off gets its
own small patch first.

| Audit item | Status | Patch |
| --- | --- | --- |
| 3.7 Legacy payroll access ends 31 Dec; server-local date | Done: roles that lose access are listed live for payroll admins; date is South African time | 0866 |
| 3.11 `LocalDate.now()` without a zone | Done for all HR code (one helper, `BusinessTime.sastToday()`) | 0866 |
| 2.2 Two runs for one period | Done: refused by the app with a clear message, and by a database trigger (V1450) for any other route. Cancelled runs do not count. Old overlapping runs are left alone and can still be worked | 0867 |
| 2.1 Pay frequency ignored | Part done: a run now refuses weekly, fortnightly or unknown pay frequency and names the employees. Pay groups and weekly runs are still open | 0867 |
| 3.1 Pension and medical not prorated | Done for joiners and leavers (days employed). Unpaid leave does not reduce them. Employer fringe amounts are still not prorated | 0867 |
| 3.8 Run warnings not stored | Done per run (V1450); shown again when a run is reopened. Per-payslip warnings are still open | 0867 |
| 3.10 Reflection in `createPayRun` / `HrService` | `createPayRun` done. `HrService` (employee create) still uses reflection | 0867 |
| 2.4 Generic `USER_READ` / `USER_UPDATE` open HR | Done: removed from every HR guard (employee register, org chart, leave, disciplinary, profiles, portal invite). Roles that only had them are listed live for HR managers and role admins; nothing is granted automatically | 0868 |
| Section 4 Payslip access | Done: a payslip (list or PDF) is read by payroll read, pay (compensation) access, or the employee themselves, and the employee sees only issued ones. Plain HR read does not open payslips | 0868 |
| Section 4 Endpoints open to any signed-in user | Pinned by a test: 44 named endpoints (37 + the 7 My pay / My leave calls, 0871) remain; a new one fails the build until added on purpose. Each still needs a person-by-person review | 0868 |
| Section 4 Line-manager rights | Done: anyone with people reporting to them sees those people on the Employees screen (working details only, no pay or personal data) and lists, approves or rejects leave for their direct reports. No permission needed; it follows the reporting lines. Cancelling leave is not extended | 0869 |
| Section 4 HR role templates | Done: six starting roles (HR team lead, HR officer, HR manager, Payroll preparer, approver, finaliser) added one at a time by a role admin. Off until chosen; nobody is given the role | 0869 |
| 2.3 Self-service My pay and My leave | Done in the app: "My pay" (issued payslips and PDF) and "My leave" (balances, requests, ask for leave, cancel while waiting) for anyone whose login is linked to an employee record. The portal is unchanged and stays for staff without a login. Leavers get no access | 0871 |
| 2.5 Tax year 2028: machinery | Done: a platform administrator enters a year as a draft in the admin app (Payroll tax years), a second administrator approves it, and an approved year is locked in the database. Payroll warns payroll admins from 1 February if next year is not approved | 0870 |
| 2.5 Tax year 2028: the figures | **Open: not loaded.** Nobody can enter them until SARS publishes the 2028 tables after the Budget (late February 2027). Nothing in this patch contains a 2028 figure | |
| 2.6 Parental, study leave pay rules | Part done: a company can set pay for maternity, paternity, study and parental leave (paid in full, not paid, or a percentage of pay). Off until chosen: every company stays at full pay. A parental leave type exists, with days granted by HR. Sharing between two parents and the UIF claim pack are still open | 0872 |
| 2.7 Encrypt sensitive columns, retention | Part done: ID, tax, passport and bank account numbers, race, disability, relatives' contact details, bank payment lines, unfinished registrations and the account number inside bank change requests are saved encrypted from now on, with a keyed hash for the duplicate-ID check. Old rows keep reading and are encrypted when a platform administrator runs "Encrypt existing records". A company may set a retention period (at least 5 years, off until set) and anonymise leavers one at a time. **Open:** issued tax certificates already issued stay in plain text (they are never edited); ER case notes and health details; relatives' dates of birth; names and e-mail of employees; a key-rotation plan | 0875 |
| 3.2 SDL base too narrow | Part done: a company switch in Payroll checks ("Work SDL on pay plus taxable benefits and travel"), **off by default**, so nothing changes until a payroll admin turns it on. When on, SDL is worked on pay and bonus plus the taxable part of travel allowance and employer medical, retirement and other benefits. UIF and PAYE are unchanged. The EMP201 no longer prints a fixed R500 000. **Open:** UIF base against its exclusions; Payroll Bureau keeps its own base; the payroll impact check still works SDL on the narrow base | 0876 |
| 3.15 Scheduler locks | Done: all 8 daily HR jobs (leave, work permit, onboarding, performance, ER, letters and goals, saved reports, reminder clean-up) now take the platform's existing database lease, so with several servers only one runs each job | 0877 |
| 3.6 Leave entitlements | Done, off until set: HR managers can give the company (and single employees) their own annual, sick and family leave days, and switch on counting leave days from each person's work schedule (V1455). With nothing set, the old 15 / 30 / 3 days and Monday to Friday apply exactly as before. **Open:** the work week is not used for accrual pace or the first-six-months sick rule beyond the scaling below; sharing days between parents and the 10-day parental minimum | 0878 |
| 3.14 UIF worksheet | Part done: a "UIF worksheet" CSV beside each EMP201 on the SARS tab (one line per person from the finalised pay runs, with a check column and a total that is compared with the EMP201). **Open:** the file the UIF declaration system takes (its layout is not assumed here), COIDA return of earnings, WSP/ATR | 0879 |
| 3.14 Employment Equity workforce profile | Part done: each employee can be given an occupational level (blank until set, V1456); the Reports tab (Workforce) shows people by level, gender and race, with foreign nationals, people not recorded and people with a disability, and downloads as a spreadsheet. A worksheet, not the government form. **Open:** the filed EEA2/EEA4 layouts, employment-equity plan targets, designated-group rules | 0880 |
| 3.3 Travel allowance election | Done as chosen: a person can be given their own taxable share of the travel allowance (percent, set on the Payroll checks tab by a payroll configuration administrator, with a reason; every change kept). Blank means the tax year's share, as before. No percentage is supplied by the system. | 0882 |
| 3.4 Payroll journal to Accounting | Done as chosen: a company switch (off) and an account code for each line; a person who may finalise runs presses "Post to Accounting" on a finalised run, which posts one journal once (earnings, employer UIF and SDL, PAYE, UIF, SDL, other deductions, ETI relief, net pay). One expense line per run, no cost-centre split. **Open:** cost centres (needs 3.13), non-cash benefits, ETI carried forward, corrections (made in Accounting; finalised runs are never edited) | 0883 |
| 3.5 Agreed deductions (part 1) | Done as chosen: loans, union dues, attachment orders (garnishee), staff purchases and other deductions taken from net pay, after tax. Each names the consent or order it rests on (required), can carry the signed document, has an amount each pay and an optional total (stops when paid), a priority, and can be paused, resumed or cancelled with a reason; every step kept. A pay that cannot bear them takes what fits in priority order and the rest stays owing. Payslips show "Agreed deductions" apart from overpayment recovery. **Open (patch 0885):** recurring taxable earnings (allowances) with their tax treatment and IRP5 codes; deductions that reduce taxable pay | 0884 |
| Loose ends: pay frequency and dead code | "Bi-weekly" was offered on the employee screens but the database and the pay-change check never accepted it, so choosing it failed. The screens now offer "Fortnightly", and the server maps any bi-weekly value to fortnightly when an employee is added or pay is changed. An unused, reflection-based helper in the employee service (which skipped the ID hash and encryption) is removed. **Open:** letting line managers cancel leave (needs a decision), portal login lockout, review of the signed-in-only endpoints | 0881 |
| 2.8 iText to HtmlPdfDocumentRenderer | Part done: the four HR PDFs (payslip, EMP201, letter, tax certificate) are printed by the shared renderer in the redesigned, branded layout (logo and brand colour, employer address and tax references, leave balances, draft/final/cancelled marks, running footer). **Not yet seen rendered here:** open one of each in the app. Payroll Bureau PDFs and other modules still use iText, so the library stays in the build. Editable templates, the payslip email and pack (sections 5 and 6) are still open | 0873, 0874 |
| Everything else in sections 3, 7, 8 | Open | |

## Notes for 0867

- Migration V1450 adds the overlap trigger and `hr_pay_run_warnings`.
- Old data: the trigger only checks new runs, moved periods and un-cancelled runs, so a company with existing overlapping runs can still finalise them.
- The existing `PayrollServiceTest` (Mockito) was extended with five tests. They were written against that file's setup and have not been run, because the Spring and Mockito libraries are not available where this was built. Run them with Maven.
- The weekly/fortnightly refusal applies to employees whose pay frequency is not exactly `MONTHLY`. The web registration page also offers `BI_WEEKLY`, which the database does not accept. That mismatch (audit 2.1) is still open.

## Notes for 0868

- No migration. Latest migration is still V1450.
- **What changes for a company:** a role that reached HR only through `USER_READ` can no longer see the employee register or org chart; one that reached it only through `USER_UPDATE` can no longer add or change employee records. The Employees screen shows an HR manager or role admin which roles are affected. Fix it in Roles by adding the HR permissions the role needs (`HR_READ`, `HR_TEAM_READ`, `HR_MANAGE`). The list shrinks as roles are fixed.
- Payroll: the old `PAYROLL_RUN` and `USER_UPDATE` payroll access still ends 31 Dec 2026 (0866). That is separate from this change.
- A person who only holds `HR_READ` no longer reads other people's payslips. Anyone linked to an employee record (`HrEmployee.userId`) can read their own issued payslips.
- The disciplinary and leave-list endpoints still accept `HR_READ`. The audit asks for `HR_ER_READ` only on disciplinary records; that is an open decision.
- `PayrollServiceTest`, `HrControllerTest` (Spring MVC) and the other Mockito/Spring tests were updated or added but not run where this was built. Run them with Maven.

## Notes for 0869

- No migration. Latest migration is still V1450.
- **Line managers.** A person linked to an employee record (`HrEmployee.userId`) who has someone reporting to them (`managerId`, not terminated) can open the employee list and employee view limited to their own team (the people below them and themselves, no pay, no personal data), and list/approve/reject leave for their *direct* reports only. They can never decide their own leave. The way in is a guard bean (`@hrManagerAccess.isManager(authentication)`), so those endpoints keep a named permission check and the signed-in-only list did not grow.
- **A tightening you may notice:** someone with leave approval and the team-only permission (`HR_TEAM_READ`) now also sees only their team's leave requests in the list, as they already could only decide for their team.
- **Role templates** are only a list in code (`HrRoleTemplates`). Adding one creates an ordinary role for that company with the permissions this system has; any it lacks are named and left out. A role with the same name is never touched. Payroll preparing, approving and finalising are kept in three separate roles.
- The team lead template adds the team below a manager and overtime approval; a line manager's own reports need no role.
- `LeaveServiceTest` (+2), `HrControllerTest` (+2) and the new `HrRoleTemplateControllerTest` are Spring/Mockito tests and were not run where this was built. Run them with Maven.

## Notes for 0870

- Migration V1451 adds `prepared_by` / `prepared_at` to `hr_statutory_tax_years` and database triggers that refuse any change to an approved year, its brackets or its rebates. Fixing an approved year later needs a deliberate migration that switches the triggers off for that statement.
- **Who:** `SUPERADMIN` only (admin app, page "Payroll tax years", `/api/v1/admin/hr/tax-years`). The administrator who enters a year cannot approve it; a second administrator must. With one administrator a year can be entered but never approved, so make sure a second administrator exists before February.
- The screen offers the last approved year's figures as a starting point, marked "to check", with the source note left blank. Nothing is saved until the administrator presses Save as draft.
- Checks on entry (typing errors only; they do not prove the figures match SARS): dates follow the tax year, brackets join up, the first starts at 0 and the last is open, rates rise, each bracket's base tax follows from the bracket above it (within R1), rebates are in order, rates are fractions, a source is stated.
- **Warning:** `GET /api/v1/hr/statutory/outlook` (payroll configuration admins). Shown on the Payroll checks screen from 1 February (SAST) while next year is not approved, and any time the current year has no approved tables. Not shown on the admin screen, as chosen.
- ETI tables and medical credits: the medical credit amounts are part of the tax year and are entered with it. ETI tables are **not** covered by this patch and remain open.
- `HrControllerTest` (a new mock bean) and `TaxYearAdminControllerTest` are Spring tests and were not run where this was built. The admin app has no test runner, so its logic is tested from `handyflow-web/src/pages/hr/adminTaxYears.test.ts`. The admin page itself was type-checked but not opened in a browser.

## Notes for 0871

- No migration. Latest migration is still V1451.
- **Owner decisions (22 Dec 2026):** one route, in the app, for everyone with a login (the audit's H1); nothing for leavers (H4: HR sends copies, so a terminated employee gets no access and the old portal behaviour is unchanged); always on, no company switch; an employee may cancel their own request only while it is waiting for approval.
- New calls under `/api/v1/hr/me`: who I am, my payslips, my payslip PDF, my leave balances, my leave requests, ask for leave, cancel a waiting request. No employee id is taken from the address or the body; the person is found from the login. A login not linked to an employee record, or a leaver, is told why and sees nothing.
- A payslip is shown only once its run is issued, and staff pay rights do not widen "My pay": a payroll person sees their own payslips there like anyone else. Use Payroll for other people's.
- Leave goes through the same service HR uses, so the balance, overlap, certificate and notification rules are unchanged. Cancelling is done as the owner of the request, never as an approver. Approved leave is still cancelled by a manager or HR.
- The 7 new calls are on the signed-in-only list because ownership is checked in the service; the guard test now pins 44.
- The separate employee portal (`/api/v1/hr/portal`) is untouched. It still has no payslip PDF and does not offer cancel.
- Not run where this was built: Spring/Mockito tests, a real browser. The server code was checked with the stub harness only (no Java compile of the new service and controller); compile and test it with Maven.

## Notes for 0872

- Migration V1452: tables `hr_leave_pay_rules` (the rules a company has chosen) and `hr_leave_pay_rule_history` (append-only: who, when, why), and `PARENTAL` added to the leave types the ledger and balances accept. No rule is inserted, so **nothing changes for any company until it chooses**.
- **Owner decisions (22 Dec 2026):** keep full pay until a company chooses; payroll configuration admins set the rules; include a parental leave type now.
- A rule is paid in full, not paid, or a percentage of pay (more than 0, less than 100). Unpaid leave is always deducted and annual, sick and family responsibility leave have no rule. A change needs a reason, applies to runs calculated afterwards, and never touches a finalised run.
- In a pay run, the part of each day not paid is counted as unpaid leave days (for example 5 days at 60% pay show 2.00 unpaid days) and the run lists a point to check naming how many employees were affected. The payslip wording still says "unpaid leave".
- **Parental leave:** handled like study leave. HR grants the employee's days as a balance (a leave adjustment), and requests are checked against it. **No number of days is built in** and nothing is shared between two parents automatically: HR records each parent's share once the parents have agreed it. The shared allowance rules and the 10-day minimum need a labour adviser to confirm before this is relied on.
- UIF: a company that pays less than full pay during these leaves should check the UIF position with an adviser. No UIF claim pack exists yet.
- Screen: "Pay during leave" on Payroll checks. Anyone with payroll or HR read sees it; only payroll configuration admins can save.
- Not run where this was built: Spring/Mockito tests and a Maven compile of the new service, controller and PayrollService change. The migration was applied twice on a scratch database and its checks tried.

## Notes for 0873

- No migration. Latest migration is still V1452.
- The payslip, EMP201, letter and tax certificate generators no longer use iText. Each builds an HTML page in code (every value goes through one escaper) and prints it with the shared `HtmlPdfDocumentRenderer`, the same way the contract and insurance documents are made. Public methods and constructors are unchanged, so callers and tests are untouched.
- **What I could not do here:** print a PDF. The renderer's libraries cannot be fetched in this workspace. The HTML for the letter and the tax certificate was generated from sample data and checked for balanced tags and escaping; the payslip and EMP201 HTML was only read and syntax-checked. **Before release, open a payslip, an EMP201, a letter (with and without a logo) and a tax certificate (issued and cancelled) and compare each with the old output.** Things to look at: page numbers in the footer, long names wrapping, a payslip that runs to two pages, the cancelled banner, and money formatting (it uses the same South African number format as before).
- The look is a close match, not pixel-identical: the same sections, wording, colours and masking (ID number to its first six digits, bank account to its last four).
- Fixed text carried over unchanged, but worth a payroll adviser's eye: the EMP201 shows SARS's bank account details, a UIF cap of R177.12 and an SDL threshold of R500,000 as fixed words, not read from the tax year. They should come from the approved year before they are relied on, so they do not go stale at the March 2027 change.
- The page footer carries the company name or document number, escaped so a name cannot break out of the style block. A logo is embedded only if its bytes really are a PNG, JPEG or GIF.
- Not run here: Maven/Spring tests, any real PDF. The existing `TaxCertificatePdfGeneratorTest` and `LetterServiceTest` will now exercise the new path and check that a PDF comes out.

## Notes for 0874

- No migration. Latest migration is still V1452.
- **The redesign from `hr-pdf-redesign.zip`**, applied on top of 0873. The zip was built before 0866 to 0873, so it was merged, not unpacked: the three shared files it changed (`HrController`, `LetterService`, `TaxCertificateService`) merged with no conflicts, and the four generators were replaced by the redesign's. 0873's own `HrPdfHtml` and its two tests are removed because the new `HrDocumentKit` and `HrDocumentsTest` replace them.
- New: `HrDocumentKit` (shared look, escaping, masking), `PayslipDocument`, `LetterDocument`, `Emp201Document`, `TaxCertificateDocument` (pure HTML builders), `HrDocumentContext` (company name, brand colour and logo, address, PAYE/SDL/UIF references), and the pass-through template `documents/hr-document.html`.
- What changed on screen: branded letterhead and brand colour, a summary strip, leave balances on the payslip (active staff only), a DRAFT watermark until a run is finalised, a "Final pay" mark, taxable benefits and how PAYE was worked out, a signature and receipt panel on letters, shaded totals on the tax certificate, and a footer with page X of Y.
- **Changed on purpose by the redesign:** the EMP201 no longer prints SARS bank details or tells people to pay with the PAYE reference. It points to the payment reference number that eFiling shows. This also removes the stale fixed-text risk noted in 0873 for the bank account. The UIF cap is no longer printed as a figure ("up to the monthly ceiling"). **The SDL line still prints the R500 000 payroll threshold as fixed text**, so it should come from the approved tax year, and a payroll adviser should confirm it, before the March 2027 change. Letters already issued keep their stored PDF; only new ones use the new layout.
- **Joined up with my earlier patches:** My pay (0871) now uses the same payslip generator, so staff downloads show leave balances and use the same file name and no-store header. The server clock is `BusinessTime` everywhere (0866 rule).
- Payslip download still follows the same access rules; a leave-balance failure never stops a payslip from downloading.
- **Not run here:** Maven/Spring tests and any real PDF print. Run `mvn test` on the HR package, especially `HrDocumentsTest` (it prints each document and reads the text back), `TaxCertificatePdfGeneratorTest`, `TaxCertificateServiceTest`, the letter tests and `HrControllerTest`. Then download one of each in the app and check: the payslip stays on one page, the watermark is faint, the pills have round ends.
- Follow-ups not done: payslip email and run pack (6.2), overtime hours and rates on the payslip, editable templates.

## Notes for 0875

- **Migration V1453.** It encrypts nothing itself, because the key is outside the database. It makes room: the sensitive columns become TEXT, the race check goes, disability becomes text, an `id_number_hash` column is added with its index, and the retention tables are created (a settings table and an append-only history). It was applied twice to a copy of a database with an employee already in it: the values survived unchanged.
- **What is encrypted now** (new and changed rows, through the same converter Payroll Bureau uses, with the existing `ENCRYPTION_KEY`; no new key and no new setting): employees' ID, tax and passport numbers, bank account, race and disability; relatives' phone, e-mail, address and notes; bank payment lines (account number); unfinished registration forms; and the account number inside a bank change request. A blank is stored as nothing, so "no ID number" and "no bank account" are still found by the data-quality checks.
- **Old rows.** Rows saved before this keep reading as plain text. A platform administrator opens **HR data protection** in the admin app, confirms a backup exists, and presses **Encrypt existing records**. It is safe to run again, works in batches, and reports counts only. Nothing runs until it is pressed. **Take a database backup first, and keep the encryption key safe: without it encrypted details cannot be read.**
- **Issued tax certificates are never edited**, so the ones already issued keep their plain-text details. Certificates issued from now on are encrypted. The page says so.
- **Duplicate ID check.** Encrypted text cannot be compared in the database, so the check uses a keyed hash of the ID number (HMAC-SHA-256, spaces and case ignored, the hash cannot be rebuilt without the key). Employees saved before this are only matched once the run above has hashed them, so run it before relying on the duplicate check for old employees.
- **Reports.** The race and disability counts are read through the decryptor. Nothing else in the HR reports reads these columns.
- **Retention.** Off until a company sets a period; a period is never less than 5 years and every change is kept with who and why. Payroll configuration admins set it (Payroll checks, "Keeping leavers' details"). An HR manager with access to sensitive records can then anonymise one leaver at a time, once the period since their last day has run out. This removes name, ID, tax, passport, bank, contact details, date of birth, gender, race, disability, notes, relatives, and the bank details on their payment lines and bank change requests. Employee number, dates, pay figures, payslips, pay runs and issued tax certificates are not touched. The action is written to the employee's audit trail without any of the values. Nothing anonymises automatically. This is not legal advice: the period is for the company's tax and labour advisers.
- **Open:** payslips of an anonymised person show "Former Employee"; issued tax certificates still carry the person's details (they are tax records and cannot be edited); ER case notes and health information are not encrypted yet; employee names and e-mail addresses stay in plain text so search keeps working; relatives' dates of birth are not encrypted; there is no key rotation (the existing key cannot be changed without a re-encryption run).
- **Not run here:** Maven/Spring tests and a real encrypt-and-read through Hibernate. The converters and the keyed hash were run through a stand-in for the key service; the SQL of the run and of anonymising was run on a scratch database. `HrServiceEmployeeTest` (it stubs the duplicate-ID count), `ReportServiceTest`, `TaxCertificateServiceTest` and `EmployeeChangeServiceTest` should be run. After deploying, open an employee, a payslip, an IRP5 and a bank-details change request to see that nothing shows as scrambled text.
- **Web:** Payroll checks has a new panel, "Keeping leavers' details". The admin app has a new page, **HR data protection**. The admin app could not be type-checked here (its packages are not installed); its small logic file was run on its own.

## Notes for 0876

- **What changed.** `hr_payroll_settings.sdl_wide_base` (V1454, default false). Payroll configuration admins switch it in Payroll checks. The calculator has a new overload; every old call still uses the narrow base, and Payroll Bureau is untouched.
- **What the wide base counts** (as you chose): pay, bonus/back pay/notice/leave payout, the taxable share of travel allowance (the same share PAYE uses), and employer medical, employer retirement and other fringe. Audit example: R30 000 pay + R5 000 employer medical + R4 000 travel gives R300 narrow and R382 wide.
- **When it applies.** To pay runs calculated after the switch is changed. Runs already calculated keep their figures; recalculate a draft to pick it up. Nothing is announced on the payslip, so note the switch date for your records.
- **Not a tax opinion.** Which base a business should use, and whether employer retirement contributions belong in it, is for the company's payroll or tax adviser. The switch exists so that choice can be made per company and so nothing changes silently.
- **EMP201.** The SDL line no longer prints "R500 000". It says employers under the SDL threshold for the tax year do not pay it. The figure itself is still enforced from the approved tax year's `sdl_threshold`.
- **Open:** the payroll impact check recalculates SDL on the narrow base, so with the switch on it can show a small SDL difference against runs made with the wide base; UIF "remuneration less exclusions" is not changed; the switch is not shown on the payslip.
- **Not run here:** Maven/Spring tests. `PayrollServiceTest`, `PayrollEngineTest`, `HrControllerTest` and `PayrollControlServiceTest` should be run (the constructors of the settings request/response were widened with the old shapes kept). The calculator tests were run in the stand-in harness; 9 mutations all caught (one needed a new test first).

## Notes for 0877

- **What changed.** Each of the eight `@Scheduled` HR jobs now runs through the shared `SchedulerLease` (the same table and class Projects already uses; no new library, no migration). With one server nothing changes. With several, only the one that gets the lease runs the job.
- **Unchanged.** Times, the SAST clock, the notifications switch (checked before the lease), and error handling.
- **Honest limit.** The lease is released when the job ends. A second server whose clock fires after the first has finished could run the job again. The reminder jobs also record what they sent in the reminder ledger, so they do not send twice; the saved-report job has no such record, so keep server clocks in sync (normal time sync is enough).
- **Not run here:** Maven, a real two-server test. A wiring test checks every HR job takes the lease and that lock names are distinct; one deliberate break was caught. `SchedulerLease` itself is unchanged.

## Notes for 0878

- **What changed.** Three new tables (V1455): company figures (with the schedule switch), single-employee figures, and an append-only history with who and why. A new Leave tab panel, "Leave days a year", shows them. HR managers change them; HR readers see them. Nothing is stored until someone saves figures.
- **Order of figures.** The employee's own, else the company's, else the standard 15 annual / 30 sick / 3 family. A blank figure falls through to the next level. Limits: annual up to 60, sick up to 180, family up to 30, two decimals.
- **How a bigger figure is earned.** The old pace (1 day per 17 weekdays at 15 days) is scaled: a 21-day person earns 21 over a full year (255 weekdays), stopping at 21. At 15 the answer is identical to before; a test compares the old and new rule week by week for two years. Sick leave in the first six months scales the same way (whole days, 1 per 26 days worked at 30); after six months the full cycle figure. Family leave is the figure once four months are served.
- **Counting days by schedule.** A company switch, off by default. When on, a new leave request counts the days of the person's assigned work schedule (a Saturday worker's Saturday counts), less public holidays. People with no schedule assigned stay Monday to Friday. Leave already requested is not recounted. Accrual pace still counts weekdays.
- **Lowering a figure** does not take days back from the ledger (earning only ever adds). If a figure was set too high, HR records an adjustment.
- **Not decided here.** Which figure suits a person (their contract, a longer working week, a company policy above the legal minimum) is for HR and a labour adviser. Nothing here says what the law requires.
- **Open:** sharing parental days between parents and the 10-day minimum (2.6); leave days in payroll proration still follow Monday to Friday; the balance screens do not yet show a person's own figure beside the balance.
- **Not run here:** Maven/Spring tests (`LeaveServiceTest` builds the service with its old constructor; the new service is an optional field so it keeps working), a real two-employee run through Hibernate. The SQL of the service was run on a scratch database; 14 mutations on the rules, service and controller are all caught (one needed a new test first).

## Notes for 0879

- **What it is.** `GET /api/v1/hr/emp201/{id}/uif-worksheet` returns a CSV for the month of one EMP201: employee number, surname, first names, ID number, passport number, start and end date, earnings, UIF employee, UIF employer, UIF total, and a "Check" column, with a total line. A "UIF worksheet" button sits beside the EMP201 button on the SARS tab. No migration.
- **What it is not.** It is a worksheet to capture a UIF declaration from. It is not the file the Department's system takes: that layout is not assumed anywhere in this code, so check the columns against it before relying on it.
- **Who and when.** Payroll export rights only; only once every pay run behind the EMP201 is finalised; cancelled runs are left out; never cached. It contains ID numbers, so it is not logged. The response header `X-UIF-Agrees-With-EMP201` says whether the lines add up to the return; the file itself is the same either way.
- **The check column** says "No ID number or passport on record" and/or "Paid but no UIF taken: check whether this person is exempt". It does not decide whether UIF was owed (that is for a payroll adviser). Text that starts like a spreadsheet formula is neutralised.
- **Open:** Employment Equity (EEA2/EEA4) reports, COIDA return of earnings, WSP/ATR (race, gender and disability are captured; they are encrypted since 0875 and would be read through the same decoder as the existing reports). Anonymised leavers show no ID in older months' worksheets.
- **Not run here:** Maven/Spring tests; a real download. The rules and wiring were run in the stand-in harness; 10 mutations on the rules, service and controller are all caught (one needed a new test for the ID column first).

## Notes for 0880

- **What changed.** `hr_employees.occupational_level` (V1456, blank, checked against seven levels: top management; senior management; professionally qualified and mid-management; skilled technical, junior management and supervisors; semi-skilled; unskilled; temporary). HR managers set it person by person under the profile ("Set occupational levels"); each change is written to the person's audit trail. Nothing else reads it.
- **The profile.** `GET /api/v1/hr/equity/profile?asOf=` counts everyone employed on the day: rows are levels (plus "No level set yet" and a total), columns are African, Coloured, Indian and White by male/female, foreign male/female, and "Not recorded", plus a count of people with a disability per row. Every person is counted once.
- **Who sees it.** Access to sensitive records (race, gender and disability) and the reports right (or HR manager). The list used to set levels carries no race, gender or disability. Race and disability are read through the decryptors from 0875.
- **Counting choices to confirm with your equity adviser.** Anyone whose nationality is not "South African" is counted as a foreign national whatever their race; someone with no gender, or a South African with no race (or "Other"), goes to "Not recorded"; the level wording is the common list and is not a quotation of any form. The worksheet says all this on screen. It is not an Employment Equity form and makes no claim about what a company must file.
- **No small-number hiding.** Unlike the general workforce report, the profile shows exact counts, because it is a worksheet for the employer's own filing and is limited to people who may see sensitive records.
- **Open:** the filed layouts (EEA2/EEA4), plan targets and numerical goals, workforce movement (promotions, recruitment, terminations by level), COIDA, WSP/ATR.
- **Not run here:** Maven/Spring tests, a real read of encrypted rows through Hibernate (the report reads through JDBC and the decoders). Run in the harness: 8 mutations on the rules, service and controller are all caught (one needed a stricter wiring test); the migration and the select/update SQL ran on a scratch database and a level outside the list was refused.

## Notes for 0881

- **Bi-weekly.** No employee can hold "BI_WEEKLY" (the database check allows monthly, weekly and fortnightly only), so there is nothing to migrate. `EmployeeChangeRules.normaliseFrequency` turns bi-weekly spellings into FORTNIGHTLY, and a blank into no frequency; it is applied when an employee is created and when pay is changed. Unknown values (for example DAILY) are still refused.
- **Screens.** The three option lists (employee changes, employees tab, registration) now offer FORTNIGHTLY.
- **Removed.** `HrService.applyOptionalFields` had no callers and set fields through reflection, bypassing the ID hash and encryption added in 0875.
- **Not changed.** Cancel-leave for line managers was left alone: it widens who may act and needs the owner's decision.
- **Not run here:** Maven/Spring tests. Run `HrServiceEmployeeTest` and `EmployeeChangeServiceTest`. In the harness: 6 tests, 5 mutations all caught; web HR tests as before.

## Notes for 0882

- **What changed.** `V1457` adds `hr_travel_election` (one optional share per employee, more than 0 and up to 1) and an append-only history (who, when, old and new share, reason). With no row, nothing changes. Payroll uses a person's share in place of the tax year's for PAYE and for the wide SDL base (0876), only when they have travel pay in the run; the run's warnings say so.
- **Who.** Reading needs payroll read access; changing needs the payroll configure right. The share is entered in percent and kept as a fraction.
- **No percentage is built in.** The code holds no 20% or 80% figure for the election; the year's share still comes from the approved tax year. Which share suits a person is for your payroll or tax adviser.
- **Pay runs already calculated** keep their figures until recalculated.
- **Not covered.** The Payroll Bureau calculator is untouched (audit 3.12); IRP5 and tax certificate wording is not changed.
- **Not run here:** Maven/Spring tests. Run `PayrollServiceTest`, `PayrollEngineTest` and `SarsPayeCalculatorTest`. In the harness: 12 tests; the migration applied twice on a scratch database (bad shares and history edits refused); 14 mutations caught; web HR tests 573 pass plus the one existing failure; type-check 38 (baseline).

## Notes for 0883

- **Off by default, nothing pre-filled.** `V1458` adds the company's switch and one account code per line (all blank), their append-only change history (who, when, why), and a record of each posted run. Accounts are the company's own codes; the code supplies none. The switch cannot be turned on until the main lines are chosen. Deductions and ETI accounts are only needed for a run that has them.
- **What is posted.** Dr salaries (total earnings) and Dr employer cost (employer UIF + SDL). Cr PAYE (PAYE + tax directed on severance, less ETI), Cr UIF (employee + employer), Cr SDL, Cr ETI relief, Cr deductions payable (medical aid, pension, other deductions) and Cr net pay. It balances because net pay is earnings less deductions; if the payslips do not add up to that (more than a cent out) nothing is posted and the reason is shown. ETI above the run's PAYE is left for a person to post by hand.
- **Once, by a person.** Only a FINALISED run, only by someone with the finalise right, one journal per run (posting key `hr:pay-run-finalised:<run id>`). A second press shows the journal already made. If Accounting is off for the company the button says so.
- **Not covered.** Cost-centre or department split (department is free text; wait for 3.13), non-cash taxable benefits, corrections (the finalised run is never edited, so a correction is a journal in Accounting), the month-end "Payroll posted" tick is left to a person.
- **Module rule.** HR now depends on Accounting's public facade (Accounting does not depend on HR). The skip-when-off check uses the same `Seams` class POS uses. Run `ArchitectureVerificationTest`; if it reports HR using `billing`, add `billing` to HR's allowed dependencies the way POS is arranged.
- **Not run here:** Maven/Spring tests and a real post to Accounting. In the harness: 15 tests; the migration applied twice on a scratch database (history and postings cannot be edited; a second posting of a run is ignored); 17 mutations all caught; web HR tests 584 pass plus the one existing failure; type-check 38 (baseline).

## Notes for 0884

- **Nothing changes until one is entered.** `V1459` adds `hr_deductions`, what each run took (`hr_deduction_takes`), an append-only history (`hr_deduction_events`), and `hr_payslips.agreed_deductions` (default 0).
- **Rights.** Entering, pausing, resuming, cancelling, changing the amount and attaching or removing consent files need the payroll prepare right; reading needs a payroll review right. Nobody can enter one for themselves. Consent files are restricted evidence (`restricted-hr-deduction`): the general evidence screens and an external auditor never see them.
- **Taken after tax.** A deduction comes off net pay after overpayment recoveries, so PAYE, UIF, SDL, earnings and the tax certificate do not change. They reach `other_deductions` (so the payroll journal's deductions line, 0883, includes them) and `agreed_deductions` (so the payslip can name them).
- **Take what fits.** In priority order (lowest number first, then the order entered), each takes its amount, or what is left owing if less, or what is left of net pay if less. A shortfall is not added to the next instalment: the debt just takes longer. Each partial or missed take is a warning on the run. The order and the limits the law places on what may be taken from pay are for your labour adviser.
- **Recalculation is repeatable.** Takes for a run are cleared when it is calculated again. The balance counts only runs that are no longer drafts or being calculated, and not cancelled.
- **Payslip label.** The line formerly called "Overpayment recovered" now shows only the recovery part; agreed deductions have their own line.
- **Not covered.** Deductions that lower taxable pay (for example a pension-type or tax-deductible item), a total-limit check against a share of pay, statements to the lender or court, and recurring taxable earnings (patch 0885).
- **Not run here:** Maven/Spring tests and a real file upload. Run `PayrollServiceTest`, `HrPayslipRecoveryTest`, `PayslipPdfGeneratorTest` and `ArchitectureVerificationTest`. In the harness: 22 tests; the migration applied twice on a scratch database (bad kinds, amounts, priorities and statuses refused; history cannot be edited; one take per run; the balance leaves out draft runs); 26 mutations, 23 caught and 3 equivalent (they cannot change the result); web HR tests 594 pass plus the one existing failure; type-check 38 (baseline).
