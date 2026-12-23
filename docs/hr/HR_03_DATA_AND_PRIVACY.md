# HR & Payroll: data, security and privacy

Table and column lists are generated in `reference/HR_TABLES.md` (96 `hr_*` tables). This document explains how the data is protected and kept. It makes no legal claim: whether the company's own practices meet POPIA or any other law is for the company and its adviser to decide.

## 1. Three layers on the employee record (`HrAccess`)

| Layer | What | Right |
| --- | --- | --- |
| Working details | Name, job title, department, manager, dates, status, contact | `HR_READ` or `HR_MANAGE`; `HR_TEAM_READ` for your own team; line managers see their direct reports' working details with no right at all |
| Personal and equity | ID number, tax number, date of birth, gender, race, disability, emergency contact, relatives | `HR_SENSITIVE_READ` |
| Pay | Salary, allowances, masked bank details | `HR_COMPENSATION_READ`; changes by `HR_COMPENSATION_MANAGE`; approval by `HR_COMPENSATION_APPROVE` |

`EmployeeViewService` returns the employee as one person may see them; the controller redacts what the caller may not read. Other modules receive only `EmployeeSummary` / `EmployeePay`.

## 2. Encryption at rest (patch 0875)

Saved encrypted from 0875 onward: ID number, tax number, passport number, bank account number, race, disability, relatives' contact details, bank payment lines, unfinished registrations (drafts) and the account number inside bank-change requests. A **keyed hash** supports the duplicate-ID check without decrypting.

- Key: `ENCRYPTION_KEY` / `app.security.encryption.key`, **32 bytes, base64**, required by `application.yaml` with **no default**. Keep it in the owner's secrets store, never in the repository.
- **Changing the key without a migration makes encrypted data unreadable.** Back the key up separately from database backups.
- Old rows keep reading. A platform administrator runs "Encrypt existing data" (`DataProtectionAdminController`, `HrDataProtectionService`) which is safe to repeat: it only touches values not yet encrypted, in small batches, and reports counts.
- Encrypted or plain sensitive values are never logged.

## 3. Documents that must never be cached or logged

These hold ID numbers or sensitive data and are served `no-store`, never cached and never logged: the UIF worksheet, the equity profile, the UIF declaration file, the equity movement and pay worksheets, the payslip pack and payslip e-mail, the COIDA earnings worksheet, the training report, and the UIF parental claim facts file.

## 4. Restricted evidence

- Consent files for agreed deductions (`restricted-hr-deduction`, patch 0884) are visible only through the deduction service. The general evidence screens and an external auditor never see them.
- Employee-relations evidence files are likewise restricted (`ErEvidenceService`): only those methods list or open them; file type is decided by checking the file's content, not its name.

## 5. What history and audit hold

| Trail | Holds | Never holds |
| --- | --- | --- |
| `hr_employee_audit` | Field names and actions | Personal or pay values |
| `hr_pay_run_events` | Each step, who, from/to state, note | Personal data |
| Settings history tables (payroll, leave pay rules, travel election, UIF declaration, payslip delivery, GL, retention, parental pools) | Old/new switch, who, reason (history cannot be edited) | Values of employees |
| `hr_payslip_email_log` | Attempt, outcome | Mail-server error text; the address is shown masked |
| Sign-in pause tables | Counts and times per company and e-mail key | Password, hash or token. The log line carries only company id and minutes, never the address |
| ER timeline | Everything that happened to a case, append-only | (Evidence files are separate and restricted) |

## 6. Retention and anonymising

`RetentionService` / `RetentionController`: a company sets how long it keeps identity details of people who have left; a manual step anonymises one person. A company with **no period set anonymises nobody**. Anonymising never touches payslips, pay runs or issued tax certificates. Every change to the setting is kept in `hr_retention_history`.

## 7. Employee self-service safety

"My pay", "My leave", "My profile", "My tax certificates", "My letters", "My training" find the person **from the login**. No call takes an employee id from the caller, so one employee cannot reach another's record by changing an address (`HrSelfService`, `SelfServiceRules`). Someone whose employment has ended gets no access. Employees see only **issued** payslips (finalised runs, and runs issued before approval existed).

Staff without a platform login use the employee portal (`HrEmployeePortalController`, invite then register/login, tenant taken from the access grant).

## 8. Payslip notes (0914)

Internal pay-run points are never shown to employees. An employee sees a note only on their own payslip, only once the run is issued, and only if it was not withdrawn. Notes cannot be changed or deleted, only withdrawn.

## 9. Sign-in protection (loose end after 0902)

Optional temporary pause after repeated wrong passwords for one e-mail at one company. **Always on** (0955; owner decision 23 Dec 2026): the platform's numbers are 5 wrong passwords and 15 minutes (`AUTH_LOCKOUT_MAX_ATTEMPTS`, `AUTH_LOCKOUT_MINUTES`), and nothing can switch it off. A company may set its own numbers under Settings > Sign-in protection, only inside the platform limits (3 to 10 wrong passwords, 5 to 1440 minutes); each change needs a reason; it can return to the platform's numbers. An administrator with the edit-user right can press **Unlock sign-in**; the action goes to the access audit.

## 10. Foreign nationals

Work-permit and passport numbers and expiry are kept (encrypted numbers). The daily job messages administrators and the employee at 90, 60, 30, 14, 7 and 1 days and on the day (`ForeignIdentityRules`); expired or within-30-days people appear as signals in Legal Compliance.

## 11. Threats considered and where they are handled

| Concern | Control |
| --- | --- |
| A manager reading someone else's pay | Pay needs a compensation right; line manager sees working details only |
| One person preparing and approving their own pay run | `PayRunWorkflowRules`; one company switch allows it and then the history says so |
| Someone entering a bonus for themselves | `PayAdjustmentService` refuses |
| A bank-detail change redirecting pay | Request, second person decides, effective date |
| Edited history | Settings history tables are locked; approved tax years locked in the database (V1451) |
| Two runs paying one period | App refusal + database trigger (V1450) |
| Reading the sign-in page for valid e-mails | Lockout log lines carry no address |
| An exported file left on a server | `no-store`, not cached; nothing logged |
