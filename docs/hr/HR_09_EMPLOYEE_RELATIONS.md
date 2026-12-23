# HR & Payroll: employee relations (discipline, grievances, incapacity)

The module records and guides a **fair procedure**; it does not decide cases and does not claim a process is lawful. The checks follow the **2025 Code of Good Practice: Dismissal as described in law-firm summaries, not the Code itself**. Wording in the code that cites a rule is a prompt for HR and a labour adviser, not advice. Company-specific values the law leaves to the employer are **company settings** (below).

## 1. Cases

Three kinds (`ErRules`): `DISCIPLINARY`, `GRIEVANCE`, `INCAPACITY` (poor performance or ill health). Every case has a number, an owner, a timeline, evidence, letters and plans.

### Rights
| Right | Does |
| --- | --- |
| `HR_ER_READ` | See cases |
| `HR_ER_MANAGE` | Open and run cases (notices, meetings, evidence, letters) |
| `HR_ER_DECIDE` | Findings, sanctions, decisions on grievances and appeals, end employment after a dismissal |
| Employee | Sees their own cases under **My cases** (what is shared with them) |

**Confidential by default** (`confidentialByDefault`): ill-health incapacity; grievances for discrimination, harassment or victimisation; harassment disciplinary cases. Confidential cases are seen only by `HR_SENSITIVE_READ` holders and the case owner. **Nobody works a case about themselves.**

### Stages
`REPORTED → INVESTIGATING → NOTICE_ISSUED → HEARING_HELD → DECIDED → APPEALED → CLOSED` (and `WITHDRAWN` from any open stage before a decision). Allowed moves by kind (`ErRules.canMove`):

| From | Disciplinary | Grievance | Incapacity |
| --- | --- | --- | --- |
| REPORTED | INVESTIGATING, DECIDED (informal), CLOSED | INVESTIGATING | INVESTIGATING |
| INVESTIGATING | NOTICE_ISSUED, DECIDED, CLOSED | DECIDED | NOTICE_ISSUED |
| NOTICE_ISSUED | NOTICE_ISSUED (re-notice), HEARING_HELD | (not used) | NOTICE_ISSUED, HEARING_HELD |
| HEARING_HELD | DECIDED | DECIDED | DECIDED, or back to INVESTIGATING |
| DECIDED | APPEALED, CLOSED | APPEALED, CLOSED | APPEALED, CLOSED |
| APPEALED | CLOSED | CLOSED | CLOSED |

Everything that happens is added to a **timeline that cannot be edited** (`hr_er_events`).

## 2. Discipline (`DisciplineService`, `DisciplineRules`)

- **Notice of hearing**: 1-20 charges in plain language (1000 characters each); date, time and venue (or online link); the meeting must be after the notice, and the notice period must meet the **company's own minimum hours** (default 48, a setting not a legal figure).
- **Chair**: chosen; **cannot be the employee or the person who brought the charges**.
- **Hearing record**: date held (not in the future, not before the notice), whether the employee attended, what was said.
- **Findings** are given per charge (`GUILTY`/`NOT_GUILTY`). A not-guilty finding on every charge allows **no sanction**.
- **Sanctions**: counselling, verbal warning, written warning, final written warning, dismissal (and suspension as a measure). Counselling, verbal and written warnings may be given informally **after the employee has been heard** (their response recorded first); a final warning or dismissal needs a **notice and a hearing**.
- **Warnings expire** after the company's validity (defaults: verbal 3, written 6, final 12 months) and the validity date is on the letter.
- **Appeal**: the decision on an appeal is recorded; the appeal window is the company's days (default 7).
- **Dismissal does not end employment by itself.** `ErTerminationService` ends it on purpose, by someone who may decide, once the employee has been told and no appeal is waiting; the next pay run then pays to the last day.
- The CCMA deadline merge field is a **calendar helper**, not advice.

## 3. Grievances (`GrievanceService`)

No private-sector statutory deadline is assumed: the time to respond is the company's setting (default 5 days). A grievance is decided, then taken to the next level if the employee is not satisfied. Categories: pay and benefits, working conditions, treatment by a manager, discrimination, harassment, victimisation and others (`ErRules.GRIEVANCE_CATEGORIES`).

## 4. Incapacity (`IncapacityService`)

For **poor performance** the case records the steps the Code expects: standard set, performance assessed, guidance and support, a reasonable time to improve (the company's **minimum review period**, default 28 days, with a warning when a plan gives less), a meeting, and the decision. For **ill health** it records the enquiry steps. A **dismissal for incapacity is blocked until the steps are recorded.**

## 5. Evidence (`ErEvidenceService`, V493)

Statements, e-mails, photographs and recordings are stored as **restricted evidence**: only the ER service methods list or open them; **not the general evidence screens and not an external auditor**. The stored file type is decided by checking the content against what its name claims.

## 6. Letters from a case

Case letters (notice of hearing, outcome, warning, appeal outcome, suspension...) are made from letter templates with the case's own merge fields (`case.*`, `hearing.*`, `outcome.*`, `warning.*`, `appeal.*`, `suspension.*`). See `HR_08` section 5.

## 7. Company settings (`ErPolicy`, `ErPolicyService`)

| Setting | Default | Meaning |
| --- | --- | --- |
| noticeHours | 48 | Minimum hours between notice and meeting |
| verbalMonths / writtenMonths / finalMonths | 3 / 6 / 12 | How long a warning stays valid |
| appealDays | 7 | Days to appeal after a decision |
| grievanceResponseDays | 5 | Days to respond to a grievance |
| minReviewDays | 28 | Minimum time for a performance improvement plan |

The defaults are the code's starting values and **not statements of what the law requires**; the company should set its own on advice.

## 8. Reminders (`ErReminderService`, 07:55 SAST)

A meeting, grievance response, telling the employee the decision, or the end of an appeal period **due tomorrow gets one reminder, and one the day after if late**, to the case owner or the company's administrators. Reminders go through `ReminderLedger` so a second server or repeat run stays quiet.

## 9. Related

Suspension (as an employee status, with two-person approval) is in `HR_08`. Employment equity and the legal-compliance cross-module view are in `HR_06`.
