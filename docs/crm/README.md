# CRM module documentation

Documentation for the HandyFlow CRM module: customers and leads, the sales pipeline, opportunities, campaigns, automation, lead capture, webhooks, and the POPIA tools that go with holding people's personal information. It covers what the module does, how it is built, how to run it, and the rules it enforces.

Most of these documents are written by hand. Four parts are **generated from the source code** so they cannot drift: the API reference (04), the table dictionary (03), the permission catalogue (05) and the test inventory (10). Regenerate them with `python3 docs/crm/tools/generate-reference.py`; add `--check` to fail when they are out of date.

## Start here

| If you are... | Read |
|---|---|
| An owner or manager deciding what the CRM is and is not | [01 Overview](01-OVERVIEW.md), then [12 Decisions and open items](12-DECISIONS-AND-OPEN-ITEMS.md) |
| A salesperson or office user | [07 User guide](07-USER-GUIDE.md) |
| Setting up scoring, routing, workflows, segments or campaigns | [16 Automation guide](16-AUTOMATION-GUIDE.md) |
| Connecting a website form, a CRM tool or another system | [15 Integrations guide](15-INTEGRATIONS-GUIDE.md) |
| Setting up roles for the people who use it | [05 Permissions](05-PERMISSIONS-AND-ACCESS.md) |
| Deploying or supporting it | [08 Operations runbook](08-OPERATIONS-RUNBOOK.md) |
| Responsible for privacy and POPIA | [09 Compliance and data protection](09-COMPLIANCE-AND-DATA-PROTECTION.md) |
| A developer changing it | [02 Architecture](02-ARCHITECTURE.md), [11 Developer guide](11-DEVELOPER-GUIDE.md), [10 Testing](10-TESTING.md) |
| Looking for a rule ("why was this refused?") | [06 Business rules](06-BUSINESS-RULES.md) |
| Looking up a term | [14 Glossary](14-GLOSSARY.md) |

## The documents

| # | Document | Kind | What it holds |
|---|---|---|---|
| 01 | [Overview](01-OVERVIEW.md) | hand | What the module is, who uses it, what it does and deliberately does not do |
| 02 | [Architecture](02-ARCHITECTURE.md) | hand | Module boundaries, layers, request flow, background jobs, front end, structural debts |
| 03 | [Data model](03-DATA-MODEL.md) | hand + generated | Rules for tables, relationships, soft delete, migration history, table dictionary |
| 04 | [API reference](04-API-REFERENCE.md) | **generated** | Every endpoint with its permission |
| 05 | [Permissions and access](05-PERMISSIONS-AND-ACCESS.md) | hand + generated | Permission catalogue, who gets what, the V1018 split, what each permission does not cover |
| 06 | [Business rules](06-BUSINESS-RULES.md) | hand | Every rule the code enforces, with limits and refusal messages |
| 07 | [User guide](07-USER-GUIDE.md) | hand | Task-by-task guide, with a walk-through checklist |
| 08 | [Operations runbook](08-OPERATIONS-RUNBOOK.md) | hand | Switches, jobs, logs, support SQL, troubleshooting |
| 09 | [Compliance and data protection](09-COMPLIANCE-AND-DATA-PROTECTION.md) | hand | POPIA consent, retention, export, erasure, marketing consent, gaps |
| 10 | [Testing](10-TESTING.md) | hand + generated | Strategy, inventory, what has and has not been run, release checklist |
| 11 | [Developer guide](11-DEVELOPER-GUIDE.md) | hand | Ground rules, recipes for common changes, mistakes already made |
| 12 | [Decisions and open items](12-DECISIONS-AND-OPEN-ITEMS.md) | hand | Decisions already taken, questions for the owner, backlog, risks |
| 13 | [Changelog](13-CHANGELOG.md) | hand | The migration history in order, and what each one added |
| 14 | [Glossary](14-GLOSSARY.md) | hand | Terms |
| 15 | [Integrations guide](15-INTEGRATIONS-GUIDE.md) | hand | Lead capture keys and the public endpoint, webhooks, signing, retries, import and export files |
| 16 | [Automation guide](16-AUTOMATION-GUIDE.md) | hand | Scoring, routing, workflows, segments, campaigns and journeys, scheduled reports, targets, with worked examples |

Also in this folder:

| File | Purpose |
|---|---|
| `tools/generate-reference.py` | Builds the generated documents from the source |
| [`/tests/CRM-TEST-DATA-PACK.md`](../../tests/CRM-TEST-DATA-PACK.md) | Test data to enter through the screens, section by section |

## Facts at a glance

Counts below are produced by the generator or counted from the source; if they disagree with a document, regenerate.

- 26 controllers, 130 endpoints, 12 permissions (the `CRM_*`, `CUSTOMER_*` and `POPIA_*` ones).
- 27 tables the module owns, plus one view it reads. Created by migrations V7 to V1023. Every CRM migration is listed in [13 Changelog](13-CHANGELOG.md).
- 7 scheduled jobs at fixed times (Africa/Johannesburg) and one outbox worker that runs every 15 seconds. All seven take the shared scheduler lease, so only one server runs each of them.
- 18 front-end sections under `/customers/:section`, one record page, 38 front-end test files.
- 74 backend test classes. See [10 Testing](10-TESTING.md) for what has actually been run.
- 281 Java files in `platform/.../crm`: 27 in `api`, 95 in `application/internal`, 44 entities and enums, 26 repositories, 84 DTOs.

## How these documents were written

They were written from the source code, the migrations and the existing tests, and every number and limit in them was read from the code, not remembered. Where the code does not settle a question (for example, who should be allowed to waive a rule), the question is written down in [12](12-DECISIONS-AND-OPEN-ITEMS.md) and not answered here.

Things the documents cannot tell you, because they were written without a running system: whether a screen looks right, whether an email arrives, and how the module behaves at the size of your data. [10 Testing](10-TESTING.md) lists what has been checked and what has not.
