# HR & Payroll: configuration and switches

Everything below is **off, empty or behaviour-preserving until someone with the right chooses otherwise**, and each company change keeps who and why in a history that cannot be edited (unless noted). Server settings are in `application.yaml` and the environment, and need a restart.

## 1. Server settings and secrets

| Name | Where | Default | Purpose |
| --- | --- | --- | --- |
| `ENCRYPTION_KEY` (`app.security.encryption.key`) | Environment / secrets store | **none, required** | 32 bytes, base64. Encrypts sensitive HR columns. Never in the repository; changing it without a migration makes data unreadable |
| `handyflow.pos.card-code-secret` | secrets store | none | Not HR |
| `HR_PAYRUN_BATCH_SIZE` (`handyflow.hr.payrun-batch-size`) | Environment | `0` (off) | Group payslip writes while calculating a pay run, 2 to 200. Switch on only after timing a large run on a test company |
| `AUTH_LOCKOUT_MAX_ATTEMPTS` (`handyflow.auth.lockout.max-attempts`) | Environment | `5` | 3 to 10 wrong passwords per e-mail and company pause the sign-in. Always on since 0955; 0 or out of range becomes 5 (or 10 if too high) |
| `AUTH_LOCKOUT_MINUTES` | Environment | `15` | 5 to 1440 minutes the pause lasts |
| `app.notifications.enabled` | Environment | `true` | Turns the scheduled reminder jobs' sending on/off |
| `handyflow.frontend-url` | Environment | `https://app.handyflow.co.za` | Link in employee-portal invitations |

## 2. Company switches and settings

| Setting | Where (screen) | Right | Default | Effect |
| --- | --- | --- | --- | --- |
| Let one person prepare and approve | Payroll checks | `PAYROLL_CONFIGURATION_ADMIN` | off | Same person may approve/finalise their own run; history records it |
| Bank file second check | Payroll checks | same | off | Confirming a bank file needs someone other than the maker |
| Nominated bank account and branch | Payroll checks | same | none | Needed by some bank layouts; only the last 4 digits are shown |
| Tax method | Payroll checks | same | `PERIODIC` | `AVERAGING` annualises the year to date; a warning says what the other method would give |
| Employment tax incentive (ETI) | Payroll checks | same | off | Needs an ETI table for the pay date; reduces PAYE on the EMP201 only |
| SDL on a wide base | Payroll checks | same | off | SDL on pay plus taxable benefits and travel |
| Payslip e-mailing | Payroll checks | same | off | Required before any payslip e-mail is sent |
| Payroll journal to Accounting | Payroll > Accounting | same | off | Account for every line is required |
| UIF declaration file: live/test | Compliance | same | test | The file is a TEST file unless LIVE is chosen |
| Cost centres, pay groups | Payroll > Costing | same | none | A pay run can be limited to a pay group |
| Travel allowance election (per person) | Payroll checks | same | blank = tax year's share | Own percent with a reason; no percentage supplied |
| Leave: company entitlements | Leave | `HR_MANAGE` | none → 15 / 30 / 3 days | |
| Leave: count days by work schedule | Leave | `HR_MANAGE` | off (Mon-Fri) | |
| Leave: carry-over cap and expiry | Leave policy | `HR_MANAGE` | none | Needs a named agreement; applies to future rollovers |
| Leave: pay rules for maternity, paternity, study, parental | Leave | `PAYROLL_CONFIGURATION_ADMIN` | full pay | Paid in full / not paid / a percentage |
| Employee-relations policy | Employee relations | `HR_ER_DECIDE` (to change) | 48 h / 3-6-12 months / 7 / 5 / 28 days | See `HR_09` |
| Retention period | Data protection | `PAYROLL_CONFIGURATION_ADMIN` (to change); anonymising one person needs `HR_MANAGE` and `HR_SENSITIVE_READ` | none (nobody anonymised) | |
| Onboarding task list | Onboarding | `HR_ONBOARDING_MANAGE` | standard list copied on first use | |
| Letter templates | Letters | `HR_LETTER_MANAGE` | standard letters | Starting wording only |
| Sign-in protection per company | Settings > Sign-in protection | settings right | server's setting | 0 = off, or 3-50 attempts and 1-1440 minutes, each change with a reason |
| Tax certificate employer settings | Tax certificates | configure | none | PAYE reference, retirement fund |

## 3. Reference data approved by platform administrators

- **Tax years** (tax tables, rebates, thresholds, medical credits, UIF/SDL settings, ETI table): enter as DRAFT, **approved by a second administrator**, locked once approved. See `HR_13`.
- **Public holidays** come from the platform's shared holiday table.
- **BCEA working-time values** (earnings threshold, 45 ordinary hours, 10 overtime hours a week, 12 hours a day, 1.5 and 2 times, rest and meal intervals) are **versioned in code** in `WorkingTimeRules.ALL`, each row with its start date and source. The threshold rows (1 April 2025 and 1 May 2026) come from **published law-firm summaries of the Minister's determinations, not the Government Gazette**. **A new row must be added each time the threshold changes and checked by a labour adviser**; a date before the first row is refused rather than guessed.

## 4. What the code deliberately does not hold

No tax percentages, no Compensation Fund maximum, no parental-leave statutory day count (HR enters its own pool), no ETI amounts, no 2028 tax figures. The only statutory figures held in code are the BCEA leave defaults (`LeaveRules`: 15 / 30 / 3 days and their accrual pace) and the versioned BCEA working-time values above; both should be confirmed by a labour adviser.
