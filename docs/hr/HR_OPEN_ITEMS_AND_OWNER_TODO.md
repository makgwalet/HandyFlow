# HR and Payroll: what is left, and what is yours to do

Written 23 Dec 2026, refreshed after patch 0919. Source: the audit of 7 Dec 2026 and `HR_AUDIT_FIX_LOG.md` (rows and notes for 0881 to 0914; 0912, 0915 to 0916 and 0918 to 0919 are Insurance Brokerage and are in its own changelog). Nothing here is legal, tax or standards advice: anything marked "adviser" needs a payroll or labour adviser before it is switched on or relied on.

## 1. Apply and run (in this order)

1. Apply patches 0866 to 0919 in numeric order from the repository root with `git am -3` (0911 to 0919 are new since the last list). New migrations since then: V1471 (0912, credit notes) and V1472 (0914, payslip notes); Flyway runs them on the next start. Use the corrected 0915 patch (one commit) if you did not apply the first copy.
2. Run `mvn test "-Dtest=za.co.handyflow.platform.hr.**"`, then `PayrollServiceTest`, `PayrollEngineTest`, `PayrollEngineAveragingTest`, `PayslipPdfGeneratorTest`, `ArchitectureVerificationTest`, `HrEndpointGuardTest`, `AuthServiceTest`, `UserManagementServiceTest`, `LeaveServiceTest`.
3. With Docker running: `mvn test "-Dtest=HrSchemaIntegrationTest"` (0904; written but never run).
4. Open one of each of the 4 new-layout PDFs, and one payslip PDF with overtime and one without.
5. Try one line-manager cancellation of leave (0910, and as a manager with no leave right, 0913) and one calculation of a pay run, then open the payslip list (0909 keeps the points per person; a run calculated before 0909 shows none until recalculated).
6. Write one note to an employee on a pay run (0914), finalise the run, and check the employee sees it on My pay and nobody else does.
7. Brokerage: issue a credit note on a test commission invoice (0912) and check the ledger entry; open the income report by branch (0916); try the clawback suggestion on a lapsed and on a cancelled policy (0918, 0919).

## 2. Dates

- Before 31 Dec: grant payroll permissions and review the "roles that no longer reach HR" panel.
- Before 1 Feb: have a second `SUPERADMIN`.
- Late Feb 2027 (after the Budget): wait for SARS figures before the 2028 tax tables (audit 2.5).

## 3. Switches and settings (all off or safe by default)

- `ENCRYPTION_KEY` (0875): 32 bytes, base64, in your secrets store. Back up the database, press "Encrypt existing records", keep the key safe. Changing it without a migration makes encrypted data unreadable.
- `HR_PAYRUN_BATCH_SIZE` (0896): 0 (off) or 2 to 200. Time a large pay run at 0 and at 50 before keeping it.
- `AUTH_LOCKOUT_MAX_ATTEMPTS` and `AUTH_LOCKOUT_MINUTES` (0900): off unless set. Since 0908 each company can also set its own numbers in Settings. Decide the numbers first (for example 5 and 15). A company can set 0 and switch the pause off even when the server has it on; say if companies should only be able to make it stricter. Since 0906 an administrator can press "Unlock sign-in" on a person.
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
| Other modules' signed-in-only endpoint reviews | Same exercise as 0899; name the module |
| ~~Line manager without a leave right reaching the cancel button~~ | Done in 0913 (your yes, 2026-12-23) |

## 6. Questions still waiting for you

0800 Security API keys; HandyFarm offline questions; sire/dam from another farm; farm access reaching production units; open POS questions; the `created_at` timezone query; Tasks EMPLOYEE link and plan limits; whether Leads sits after Clients in the navigation; module catalogue price and activation for Insurance and Insurance Brokerage; HR decision H2 (payslip delivery default: the safe default is off) and H5 (price model). Insurance Brokerage items built since: credit notes (0912, with a ready-filled one on the review flag, 0915), branch reporting (0916), a days-left clawback suggestion (0918) and clawbacks on cancelled policies (0919). Splits between advisers are built too (0924, V1473; report only, no payouts). Still not built: client portal, integrations, and a purchasable module price. Open decisions there: whether cancelling a policy should raise a credit note by itself (today staff issue it), and a refund process for money already received (stays with your accountant).

## 7. Things that were never run here

Also for 0912 to 0919: the credit note, payslip note and clawback services against a real database through the application, the real ledger posting, and a browser.


Maven, Spring, Mockito and Hibernate tests, real mail, real PDF and ZIP output, timings, Docker tests, and the screens in a browser. Every patch's notes in `HR_AUDIT_FIX_LOG.md` say what was and was not run.
