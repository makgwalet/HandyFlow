# HR and Payroll: what is left, and what is yours to do

Written 23 Dec 2026, refreshed after patch 0932. Source: the audit of 7 Dec 2026 and `HR_AUDIT_FIX_LOG.md` (rows and notes for 0881 to 0914; 0912, 0915 to 0916, 0918 to 0919 and 0924 to 0932 are Insurance Brokerage or other-module work and are in its own changelog). Nothing here is legal, tax or standards advice: anything marked "adviser" needs a payroll or labour adviser before it is switched on or relied on.

## 1. Apply and run (in this order)

1. Apply patches 0866 to 0932 in numeric order from the repository root with `git am -3` (use the corrected 0915 patch; 0920 to 0932 are new since the last list). New migrations since 0911: V1471 (0912, credit notes), V1472 (0914, payslip notes), V1473 (0924, adviser splits), V1474 (0926, client links), V1475 (0927, policy files), V1476 (0930, fees on client links), V1477 (0932, split start dates); Flyway runs them on the next start. Set `handyflow.pos.card-code-secret` and `ENCRYPTION_KEY` only in your secrets store, never in the repository.
2. Run `mvn test "-Dtest=za.co.handyflow.platform.hr.**"`, then `PayrollServiceTest`, `PayrollEngineAveragingTest`, `PayrollEngineLeavePayTest`, `PayrollEnginesShareCalculatorTest`, `ArchitectureVerificationTest`, `HrEndpointGuardTest`, `PublicPathsPinnedTest`, `UsageEndpointGuardTest`, `AdminImpersonateGuardTest`, `AuditReportCommentAccessTest`, the brokerage tests (`za.co.handyflow.platform.insurancebrokerage.**`), `AuthServiceTest`, `UserManagementServiceTest`, `LeaveServiceTest`.
3. With Docker running: `mvn test "-Dtest=HrSchemaIntegrationTest"` (0904; written but never run).
4. Open one of each of the 4 new-layout PDFs, and one payslip PDF with overtime and one without.
5. Try one line-manager cancellation of leave (0910, and as a manager with no leave right, 0913) and one calculation of a pay run, then open the payslip list (0909 keeps the points per person; a run calculated before 0909 shows none until recalculated).
6. Write one note to an employee on a pay run (0914), finalise the run, and check the employee sees it on My pay and nobody else does.
7. Brokerage: issue a credit note on a test commission invoice (0912) and check the ledger entry; open the income report by branch (0916); try the clawback suggestion on a lapsed and on a cancelled policy (0918, 0919).
8. Brokerage, new since the last list: a policy split from today and one from a past date, and a renewal keeping the versions (0924, 0932); an adviser statement and its CSV as admin and as a plain adviser (0925); make a client link, open it logged out, share a policy file, switch the link off and reload (0926, 0927); a link with and without fees (0930).
9. Security changes to try: logged out, the audit confirmation link and the debt-collection webhook (0922); as someone without billing or invite rights, the Team screen has no seat meter (0928); a tenant token is refused on `/api/v1/admin/auth/impersonate` (0929); with engagement scoping on, a named reviewer outside the engagement can comment on a report in factual review (0931).

## 2. Dates

- Before 31 Dec: grant payroll permissions and review the "roles that no longer reach HR" panel.
- Before 1 Feb: have a second `SUPERADMIN`.
- Late Feb 2027 (after the Budget): wait for SARS figures before the 2028 tax tables (audit 2.5).

## 3. Switches and settings (all off or safe by default)

- `ENCRYPTION_KEY` (0875): 32 bytes, base64, in your secrets store. Back up the database, press "Encrypt existing records", keep the key safe. Changing it without a migration makes encrypted data unreadable.
- `HR_PAYRUN_BATCH_SIZE` (0896): 0 (off) or 2 to 200. Time a large pay run at 0 and at 50 before keeping it.
- `AUTH_LOCKOUT_MAX_ATTEMPTS` and `AUTH_LOCKOUT_MINUTES` (0900): always on since 0955 (owner decision 23 Dec 2026). The platform's numbers are 5 and 15 unless you set these; a company's own numbers must stay within 3 to 10 wrong passwords and 5 to 1440 minutes, and nobody can switch the pause off. V1484 brings any stored company numbers inside those limits and keeps a history line for each; check which companies it touched. Run Maven first on 0955; I could not run Spring here. Since 0906 an administrator can press "Unlock sign-in" on a person.
- Payslip e-mail (0893): default off; try it with a test mailbox.
- UIF declaration (0890): confirm the E03 layout with the Department / uFiling before the first live upload.

## 4. Needs a payroll or labour adviser

SDL base, leave pay rules, entitlements, retention periods, equity (EE) counting choices, UIF worksheet and declaration columns, UIF base exclusions, travel shares, account mapping, deduction order, allowance taxability, whether "failed" training attendance counts, the COIDA earnings basis (you type the maximum; none is held in code), the parental pool day figure (HR's own number; the 10-day minimum is an adviser's rule), and the claim form for UIF parental claims (0905 is a fact sheet only).

## 5. Open items still to build

| Item | Why it is open |
|---|---|
| 2.5 the 2028 figures | Waiting for SARS after the Budget |
| 2.8 editable templates; Payroll Bureau PDFs still on iText | Larger change; not started |
| 3.2 UIF base exclusions, wide-base payroll impact check | Needs an adviser's rule |
| 3.5 deductions that lower taxable pay | Needs an adviser's rule |
| 3.9 PDF and export steps | Batching (0896) is untimed |
| 3.13 groups with their own frequency or pay date; EMP501 | EMP501 not built |
| 3.14 WSP/plan side, promotions in EEA2, EEA4 lists, real EEA2/EEA4 layouts | Layouts need confirming |
| 3.16 service-level integration tests (pay run, EMP201, UIF, training report) | Need the full Spring context and Docker; only you can run them |
| ~~Per-payslip view on the employee's own payslip screen~~ | Done in 0914 as notes payroll staff write; internal points are never shown. Notes are not in the payslip PDF or e-mail |
| Employer fringe proration; ETI carried forward; non-cash benefits in the journal | Need an adviser's rule |
| Payroll Bureau differences | Not started |
| ~~Deleting `SarsPayrollCalculator` and its test~~ | Done in 0917 (your yes, 2026-12-23) |
| ~~Other modules' signed-in-only endpoint reviews~~ | Done in 0921 and 0923 (`docs/SIGNED_IN_ONLY_ENDPOINT_REVIEW_2026-12-23.md`). Decisions taken: usage snapshot restricted (0928), impersonate second lock (0929), audit comment mismatch fixed (0931) |
| Events payment webhook public path | Inert until a real provider adapter exists; then add it to `SecurityConfig` and remove it from DEFERRED in `PublicPathsPinnedTest` |
| Brokerage: should cancelling a policy raise a credit note by itself? | Decided and built in 0934: a company setting, off by default (V1478). Reinstating does not undo a credit note |
| ~~Line manager without a leave right reaching the cancel button~~ | Done in 0913 (your yes, 2026-12-23) |

## 6. Questions still waiting for you

0800 Security API keys; HandyFarm offline questions; sire/dam from another farm; farm access reaching production units; open POS questions; the `created_at` timezone query; Tasks EMPLOYEE link and plan limits; whether Leads sits after Clients in the navigation; module catalogue price and activation for Insurance and Insurance Brokerage; HR H2 (payslip delivery default; safe default is off) and H5 (price model); whether line managers should reach finished leave (0910; today it needs LEAVE_ADJUST); module catalogue price and activation for Insurance and Insurance Brokerage; HR decision H2 (payslip delivery default: the safe default is off) and H5 (price model). Insurance Brokerage items built since: credit notes (0912, with a ready-filled one on the review flag, 0915), branch reporting (0916), a days-left clawback suggestion (0918) and clawbacks on cancelled policies (0919). Splits between advisers are built too (0924, V1473; report only, no payouts). Still not built: client portal, integrations, and a purchasable module price. Open decisions there: a refund process for money already received (stays with your accountant).

## 7. Things that were never run here

Also for 0912 to 0932: the credit note, payslip note, clawback, split, statement, client link and policy file services against a real database through the application, real file storage, the real ledger posting, the real security chain, and a browser. The Java mapping of the income query's new date column (0932) has not been exercised.


Maven, Spring, Mockito and Hibernate tests, real mail, real PDF and ZIP output, timings, Docker tests, and the screens in a browser. Every patch's notes in `HR_AUDIT_FIX_LOG.md` say what was and was not run.
