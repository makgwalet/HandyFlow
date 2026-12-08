# Accountant module documentation

Documentation for the HandyFlow Accountant module: the practice-management and client-compliance workspace for accounting practices. It covers what the module does, how it is built, how to run it, and the rules it enforces.

Most of these documents are written by hand. Four parts are **generated from the source code** so they cannot drift: the API reference (04), the table dictionary (03), the permission catalogue (05) and the test inventory (10). See [Keeping this current](#keeping-this-current).

## Start here

| If you are... | Read |
|---|---|
| A partner or practice owner deciding what this is | [01 Overview](01-OVERVIEW.md), then [12 Decisions and open items](12-DECISIONS-AND-OPEN-ITEMS.md) |
| An accountant, manager or clerk using it | [07 User guide](07-USER-GUIDE.md) |
| A client of a practice using the portal | [15 Client portal guide](15-CLIENT-PORTAL-GUIDE.md) |
| Setting up roles for a practice | [05 Permissions](05-PERMISSIONS-AND-ACCESS.md), [ROLE-TEMPLATES](ROLE-TEMPLATES.md) |
| Deploying or supporting it | [08 Operations runbook](08-OPERATIONS-RUNBOOK.md) |
| Responsible for compliance and privacy | [09 Compliance and data protection](09-COMPLIANCE-AND-DATA-PROTECTION.md) |
| A developer changing it | [02 Architecture](02-ARCHITECTURE.md), [11 Developer guide](11-DEVELOPER-GUIDE.md), [10 Testing](10-TESTING.md) |
| Looking for a rule ("why was this refused?") | [06 Business rules](06-BUSINESS-RULES.md) |
| Looking up a term | [14 Glossary](14-GLOSSARY.md) |

## The documents

| # | Document | Kind | What it holds |
|---|---|---|---|
| 01 | [Overview](01-OVERVIEW.md) | hand | What the module is, who uses it, what it does and deliberately does not do |
| 02 | [Architecture](02-ARCHITECTURE.md) | hand | Module boundaries, layers, request flow, jobs, frontend, known structural debts |
| 03 | [Data model](03-DATA-MODEL.md) | hand + generated | Rules for tables, relationships, immutable rows, migration history, table dictionary |
| 04 | [API reference](04-API-REFERENCE.md) | **generated** | Every endpoint with its permission |
| 05 | [Permissions and access](05-PERMISSIONS-AND-ACCESS.md) | hand + generated | Client access, permission catalogue, segregation of duties, retiring legacy permissions |
| 06 | [Business rules](06-BUSINESS-RULES.md) | hand | Every rule the code enforces, with the refusal codes |
| 07 | [User guide](07-USER-GUIDE.md) | hand | Task-by-task guide for practice staff, with a walk-through checklist |
| 08 | [Operations runbook](08-OPERATIONS-RUNBOOK.md) | hand | Deploy, switches, jobs, logs, support SQL, troubleshooting, rollback |
| 09 | [Compliance and data protection](09-COMPLIANCE-AND-DATA-PROTECTION.md) | hand | FIC Act, tax record keeping, POPIA, retention, security gaps, incident steps |
| 10 | [Testing](10-TESTING.md) | hand + generated | Strategy, inventory, what has and has not been run, release checklist |
| 11 | [Developer guide](11-DEVELOPER-GUIDE.md) | hand | Ground rules, recipes for common changes, mistakes already made |
| 12 | [Decisions and open items](12-DECISIONS-AND-OPEN-ITEMS.md) | hand | Decisions register, inputs needed from practices, backlog, risks |
| 13 | [Changelog](13-CHANGELOG.md) | hand | Patch by patch: what changed and which migration |
| 14 | [Glossary](14-GLOSSARY.md) | hand | Terms |
| 15 | [Client portal guide](15-CLIENT-PORTAL-GUIDE.md) | hand | Plain-language guide a practice can give its own clients |
| 16 | [Printed documents](16-PRINTED-DOCUMENTS.md) | hand | Every PDF the module prints, what each must contain, the title rules, and how they are checked |

Also in this folder:

| File | Purpose |
|---|---|
| [ACCOUNTANT-AUDIT-AND-UPGRADE-PLAN.md](ACCOUNTANT-AUDIT-AND-UPGRADE-PLAN.md) | The audit, what each patch delivered, gaps found and the order to close them |
| [ROLE-TEMPLATES.md](ROLE-TEMPLATES.md) | Starting points for practice roles, with the reasons |
| `check-permission-split.sql`, `check-role-templates.sql`, `check-legacy-readiness.sql` | Read-only checks to run before changing roles |
| `retire-legacy-permissions.sql` | Guarded script that removes the two legacy permissions from roles, run by hand |
| `tools/generate-reference.py` | Builds the generated documents from the source |

## Facts at a glance

Counts below are produced by the generator; if they disagree with a document, regenerate.

- 19 controllers, 151 endpoints, 34 permissions.
- 47 documented tables, of which 23 were created by migrations V1081 to V1094. Next free migration: V1095.
- 7 scheduled jobs (Africa/Johannesburg), none yet using the shared scheduler lease.
- 15 navigation sections on the front end.
- 215 backend tests and 60 front-end tests are in the inventory; see [10 Testing](10-TESTING.md) for what has actually been run and 11 known pre-existing front-end failures.

## Things to know before relying on this

These are stated in full in [12](12-DECISIONS-AND-OPEN-ITEMS.md) and are repeated here because they matter most:

1. Tax invoices and credit notes are **off by default** and need a gate to be opened. A fee note is not a VAT tax invoice.
2. The deadline engine does not yet read approved tax rule versions.
3. The scheduled jobs have no lock; run one application instance, or duplicate reminder emails are possible.
4. Reads of identity documents are not audited, only changes are.
5. Tests that need Mockito or a Spring context, and the SQL inside services, were not run in the build environment.

## Keeping this current

```
python3 docs/accountant/tools/generate-reference.py          # rewrite generated parts
python3 docs/accountant/tools/generate-reference.py --check  # exit non-zero if out of date
```

The generator reads the controllers, the migrations and the test sources. If it warns that a controller or table has no entry, add one to `CONTROLLER_TITLES` or `TABLE_PURPOSE` at the top of the script. When you add a patch, add a row to [13 Changelog](13-CHANGELOG.md) in the same commit. The recipe is in [11 Developer guide](11-DEVELOPER-GUIDE.md).

Never edit the text between `<!--GEN:...-->` markers or anything in 04 by hand; the next run overwrites it.
