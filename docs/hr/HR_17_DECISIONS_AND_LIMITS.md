# HR & Payroll: owner decisions, known limits and open items

Source: the HR and Payroll audit of 7 Dec 2026 and `HR_AUDIT_FIX_LOG.md` (per-patch notes 0866 to 0914). The owner's current to-do list is `HR_OPEN_ITEMS_AND_OWNER_TODO.md`. Nothing here is a legal, tax or standards-conformity claim.

## 1. Decisions taken (owner, December 2026)

| Decision | Result |
| --- | --- |
| Payroll safety first | A run **refuses** weekly or fortnightly employees until pay groups can carry them, naming them |
| Overlapping periods | A second run for an overlapping period is **refused** (app and database trigger) |
| 31 Dec access cut-off | Legacy `PAYROLL_RUN` / `USER_UPDATE` end on 31 Dec 2026; roles that lose access are listed live |
| Generic user rights | `USER_READ` / `USER_UPDATE` removed from every HR guard; nothing granted automatically |
| Line managers | Follow reporting lines (view, leave approve/reject/cancel); no permission needed |
| Starting roles | Six HR/payroll templates, added one at a time by a role admin |
| Self-service | My pay, My leave, My profile etc. for linked logins; portal stays for staff without a login |
| SDL base | Company switch, **off** |
| Travel allowance | Per-person taxable share with a reason; none supplied by the system |
| Journal | One journal per finalised run, off by default, no cost-centre split unless mapped |
| Deductions | Loans, union dues, garnishee, staff purchases, other; after tax; consent named |
| Cost centres / pay groups | Part 1 and 2 built; groups with their own frequency or pay date still open |
| Payslip e-mail | Off until a configurer turns it on |
| UIF declaration | Test file unless LIVE chosen |
| Parental leave pool | HR's own day figure; no statutory number held |
| Sign-in lockout | Off unless set; per-company numbers; admin unlock |
| Old calculator | `SarsPayrollCalculator` deleted (0917); HR and Payroll Bureau use `SarsPayeCalculator` |
| Notes on payslips | Payroll writes; employee sees on their own payslip once issued; internal points never shown |
| Standing rules | No second general ledger; no invented prices or tax figures; no PCI/legal compliance claims; AI paused; signed or approved records never edited in place |

## 2. Known limits (built as designed, worth knowing)

- **Monthly pay frequency only.** Weekly and fortnightly pay runs are refused until pay groups carry their own frequency or pay date (open).
- **Employer fringe amounts are not prorated** for part months (employee pension and medical are).
- **Unpaid leave does not reduce** pension or medical aid.
- **Leave:** the work week is not used for accrual pace or the first-six-months sick rule.
- **Payslip notes are not in the payslip PDF or e-mail.**
- **Public holiday work** is recorded but not paid from the attendance/overtime module; HR decides.
- **ETI carried forward**, **UIF base exclusions**, **deductions that lower taxable pay**, **non-cash benefits in the journal** need an adviser's rule and are not built.
- **Runs calculated before patch 0909** have no per-person points until recalculated.
- **Reports and worksheets** are working papers, not the filed forms (EEA2/EEA4, Return of Earnings, WSP/ATR); EMP501 reconciliation is not built.
- **The working-time threshold** and BCEA figures are versioned in code from law-firm summaries, not the Gazette; they need yearly review.
- **Training and Contracting links:** HR reads Training by SQL; Contracting is connected only through the published summary.

## 3. Open items (not built)

| Item | Why |
| --- | --- |
| 2028 tax tables | SARS publishes after the Budget (late Feb 2027); nothing in code |
| Editable PDF templates; Payroll Bureau PDFs still on iText | Larger change |
| UIF base exclusions; wide-base payroll impact check | Adviser's rule |
| Deductions that lower taxable pay | Adviser's rule |
| PDF and export steps timing; batching untimed | Needs a timed large run |
| Groups with own frequency/pay date; EMP501 | Not built |
| WSP/plan side; promotions in EEA2; EEA4 lists; real EEA2/EEA4 layouts | Layouts need confirming |
| Service-level integration tests (pay run, EMP201, UIF, training report) | Full Spring context and Docker; only the owner can run |
| `HrSchemaIntegrationTest` | Written (0904), never run |
| Payroll Bureau differences | Not started |
| Review of the remaining signed-in-only endpoints person by person | Pinned by a test; review open |

## 4. Questions waiting for the owner

HR H2 (payslip delivery default; safe default off) and H5 (price model); finished leave for line managers (decided 23 Dec 2026 and built in 0957: managers see it within their reporting line without the private reasons; cancelling finished leave still needs `LEAVE_ADJUST`); module catalogue price and activation; plus the cross-module questions in the open-items doc.

## 5. Items that need a payroll or labour adviser

SDL base, leave pay rules, entitlements, retention periods, equity counting choices, UIF worksheet and declaration columns, UIF base exclusions, travel shares, account mapping, deduction order, allowance taxability, whether failed training counts, the COIDA earnings basis (the maximum is typed by the user), the parental pool figure, ER policy figures, carry-over agreements, letter wording, the working-time threshold rows.
