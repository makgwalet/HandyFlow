# HR & Payroll: architecture

## Stack

Spring Boot 3.4.5 (Spring Modulith, Java 21), PostgreSQL 16 with Flyway migrations, JPA plus JdbcTemplate for set-based queries, Lombok. Web: React, Vite, TypeScript, React Query, vitest. PDFs are printed from HTML by the shared `HtmlPdfDocumentRenderer`.

## Package layout (`platform/src/main/java/za/co/handyflow/platform/hr`)

| Package | Holds | Count (approx.) |
| --- | --- | --- |
| `api` | REST controllers (`/api/v1/hr/...`) | 38 (plus the employee portal controller in `application/internal`) |
| `application/internal` | Services, schedulers, PDF/HTML document builders | 120 |
| `domain/model` | JPA entities and the **pure rules** classes (`*Rules`): no database, no clock | 132 |
| `domain/repository` | Spring Data repositories | 52 |
| `dto` | Request and response records | 80 |

The full class list with each class's own comment is in `reference/HR_CODE_MAP.md`.

### The pattern

1. **Controller** checks the right with `@PreAuthorize` and maps the request.
2. **Service** loads, checks who is asking, applies a **Rules** class, writes, and records history.
3. **Rules** classes are pure functions so they run in a plain unit test without Spring. Most statutory and workflow logic lives here (`LeaveRules`, `PayRunWorkflowRules`, `DeductionRules`, `Emp201Rules`, `ErRules`, `OvertimeRules`...).
4. **Time** never comes from `LocalDate.now()` in HR code; it is `BusinessTime.sastToday()`.

### Module boundaries

Spring Modulith enforces the allowed dependencies in each `package-info.java`. Other modules receive HR data only through two published views:

- `EmployeeSummary`: name and contact, without ID, tax number, date of birth, race, salary, allowances or emergency contact.
- `EmployeePay`: one number plus frequency, a separate call so only code that needs pay ever gets it.

HR reads the Training tables by SQL on purpose so it does not depend on the Training module's code. Employee creation publishes `EmployeeCreatedEvent`, which starts onboarding in its own transaction so an onboarding problem can never block employee creation. Career-timeline lines are written by a plain (not after-commit) listener in the same transaction as the change (`CareerRecorder`).

## Key flows

### Pay run

```
create (DRAFT) → calculate (PREPARED) → approve (APPROVED) → finalise (FINALISED, locked)
                      ↑   send back       ↓
                      └──── (to DRAFT) ───┘
CANCELLED only while DRAFT, with a reason (send a run back first). COMPLETED = legacy state from before approval existed.
```

`PayrollService` calculates; `PayrollEngine` is a thin adapter over `SarsPayeCalculator`; `PayrollControlService` owns approve/finalise/lock and the history (`hr_pay_run_events`); `StatutoryRulesService` supplies the approved rules or refuses. Details in `HR_05_PAYROLL.md`.

### Leave

Balances are the **sum of dated, append-only movements** in `hr_leave_ledger` (OPENING, ACCRUAL, CARRY_FORWARD, ADJUSTMENT, RESERVED, RELEASED, TAKEN, REVERSAL, EXPIRY). A request reserves days when made, releases them on reject/cancel, and turns them into TAKEN on approval (`LeaveService`).

### Employee change control

Changes to pay or bank details are a request, a decision by someone else, and an effective date (`EmployeeChangeService`); the employee row is untouched until the date, and payroll applies due changes just before it calculates.

## Data protection design

Detailed in `HR_03_DATA_AND_PRIVACY.md`. In short: sensitive columns encrypted with the platform key, a keyed hash for duplicate-ID checks, three access layers on the employee record (`HrAccess`), restricted evidence for consent files, and "never cached, never logged" rules for worksheets that hold identity numbers.

## Scheduling and multi-server safety

Eight daily jobs run in `Africa/Johannesburg` and each takes the platform's database lease so only one server runs it (`HR_12_SCHEDULED_JOBS.md`). Reminders go through `ReminderLedger`, an atomic insert so a repeat run or second server stays quiet.

## Web structure (`handyflow-web/src/pages/hr`)

`HrPage` hosts the section router (`/hr/:section?`); `EmployeeRegistrationPage` is `/hr/employees/new`. One component family per area (for example `PayRunControls`, `PayRunPaymentsPanel`, `LeaveTab`, `ErCaseDetail`, `PerfReviewPanel`), with `*.test.tsx` beside them (64 web test files). Section visibility comes from `HR_SECTIONS` in `navigation/moduleSections.ts`. The employee portal is a separate sign-in for staff without a platform login.

## Tests

See `HR_16_TESTING.md`. 179 Java test files and 64 web test files cover HR.
