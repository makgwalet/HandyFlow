# HR & Payroll module: documentation index

Written 23 Dec 2026, describing the module as built **after patch 0934**. The HR audit history is in `HR_AUDIT_FIX_LOG.md`; the owner's to-do list is `HR_OPEN_ITEMS_AND_OWNER_TODO.md`. Nothing in these documents is a legal, tax or standards-conformity claim.

## Read in this order

| # | Document | For | Contents |
| --- | --- | --- | --- |
| 01 | `HR_01_OVERVIEW.md` | everyone | What the module is and is not, screens, relationships, principles |
| 02 | `HR_02_ARCHITECTURE.md` | developers | Packages, patterns, module boundaries, flows, tests |
| 03 | `HR_03_DATA_AND_PRIVACY.md` | owner, developers, security | Access layers, encryption, never-cached files, audit trails, retention |
| 04 | `HR_04_ACCESS_MODEL.md` | admins, security | Every HR and payroll permission, the 31 Dec cut-off, line-manager rights, segregation of duties |
| 05 | `HR_05_PAYROLL.md` | payroll, developers | Pay run lifecycle, calculation order, pay items, controls, after-finalise steps |
| 06 | `HR_06_STATUTORY.md` | payroll, owner | Tax years, EMP201, UIF, COIDA, equity, training report, certificates |
| 07 | `HR_07_LEAVE_ATTENDANCE_OVERTIME.md` | HR | Leave ledger, policy, pay rules, parental pool, attendance, overtime |
| 08 | `HR_08_EMPLOYEE_LIFECYCLE.md` | HR | Hire, onboarding, change control, self-service, letters, termination, reports |
| 09 | `HR_09_EMPLOYEE_RELATIONS.md` | HR | Discipline, grievances, incapacity, evidence, settings |
| 10 | `HR_10_PERFORMANCE.md` | HR, managers | Cycles, reviews, 360, goals, plans |
| 11 | `HR_11_CONFIGURATION.md` | admins | Server settings, company switches and defaults, what the code does not hold |
| 12 | `HR_12_SCHEDULED_JOBS.md` | support | Daily jobs, times, recipients, leases |
| 13 | `HR_13_ADMIN_SETUP_GUIDE.md` | admins | Set-up in order, first run, calendar of recurring work |
| 14 | `HR_14_USER_GUIDES.md` | all roles | Task guides by role |
| 15 | `HR_15_OPERATIONS_RUNBOOK.md` | support | Monthly checklist, troubleshooting, incidents, backups, year-end |
| 16 | `HR_16_TESTING.md` | developers, QA | Tests that exist, commands, conventions, what was never run |
| 17 | `HR_17_DECISIONS_AND_LIMITS.md` | owner | Decisions taken, known limits, open items, adviser items |
| 18 | `HR_18_GLOSSARY.md` | everyone | Terms |
| ref | `reference/HR_API_REFERENCE.md` | developers | 365 endpoints with rights (generated) |
| ref | `reference/HR_TABLES.md` | developers | 96 tables with columns (generated) |
| ref | `reference/HR_CODE_MAP.md` | developers | Every class with its own comment (generated) |

## Who should read what

| Role | Start with |
| --- | --- |
| Owner | 01, 03, 04, 11, 13, 17 |
| HR officer / manager | 01, 07, 08, 09, 10, 14 |
| Payroll preparer / approver | 05, 06, 14, 15 |
| Administrator | 04, 11, 13 |
| Support | 12, 15 |
| Developer | 02, 03, 05, 16, reference |
| Auditor | 03, 04, 05, 06, 17 |

## Keeping the documents true

1. A patch that changes behaviour updates the matching document and the "after patch" line above.
2. A new endpoint, table or class means the generated references need regenerating (see `reference/README.md`).
3. New switches go in `HR_11`; new daily jobs in `HR_12`; new decisions in `HR_17` and the fix log.
4. Statements about statutory figures must say where the figure comes from and that a labour or payroll adviser confirms it.

## Not covered here

The Payroll Bureau module (separate documents), the Training module, Recruiter, Accounting (other than the HR journal), and the admin app beyond the tax-year screens.
