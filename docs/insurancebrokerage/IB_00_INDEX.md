# Insurance Brokerage documentation: index

State: after patch 0934 (documentation added in 0936; no code changed). Read `IB_13` for what is decided, not built and stale.

| Document | For | Contents |
| --- | --- | --- |
| `IB_01_OVERVIEW.md` | everyone | What the module is and is not; screens; principles |
| `IB_02_ARCHITECTURE.md` | developers | Packages, layers, data flow, ledger and notification links |
| `IB_03_DATA_AND_PRIVACY.md` | owner, developers | What is held, what is never held, history, client link and file security, threats |
| `IB_04_ACCESS_MODEL.md` | admin, developers | Permissions, adviser and branch limits, rights by area, segregation of duties |
| `IB_05_POLICY_AND_CLIENT_LIFECYCLE.md` | users, developers | Clients, quotes, policy states, renewals, endorsements, claims, complaints, leads, onboarding |
| `IB_06_COMMISSION_AND_MONEY.md` | accountant, commission clerk | Agreements, expected commission, statements, clawbacks, invoice, payments, credit notes, splits, income |
| `IB_07_CLIENT_LINK_AND_DOCUMENTS.md` | staff | Policy documents and the private client link |
| `IB_08_CONFIGURATION_AND_JOBS.md` | admin, operations | Settings, lists, limits, the daily job, migrations |
| `IB_09_ADMIN_SETUP_GUIDE.md` | admin | Step-by-step set-up and first-month checks |
| `IB_10_USER_GUIDES.md` | each role | Task tables for advisers, admins, clerks, readers |
| `IB_11_OPERATIONS_RUNBOOK.md` | operations | Symptoms, causes, incidents, backups |
| `IB_12_TESTING.md` | developers | Tests that exist, how to run, what was never run |
| `IB_13_DECISIONS_AND_LIMITS.md` | owner | Decisions, audit findings status, not built, open questions |
| `IB_14_GLOSSARY.md` | everyone | Terms |
| `reference/` | developers | Generated endpoint, table and class references |
| `INSURANCEBROKERAGE_CHANGELOG.md` | everyone | Patch-by-patch history (the source of record) |
| `BROKERAGE_STATUS.md` | owner | Original audit and plan; mostly historical |

## Reading orders
- **New owner:** 01, 13, 03, 06, 09.
- **New administrator:** 09, 04, 08, 10.
- **New developer:** 01, 02, 03, 04, 12, reference.
- **Accountant:** 06, 07, 13.

## Ground rules that apply everywhere
No compliance or tax claims are made; no client identity numbers are stored; AI is paused; nothing posts to the ledger except commission invoices, their payments and credit notes; signed, closed and issued records are never edited, only replaced by new entries.
