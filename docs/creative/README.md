# HandyFlow Creative: documentation set

Written 2 December 2026 from the code on branch `claude/compliance-tender-audit` (patches 0245 to 0268 applied). Nothing was compiled or run to write it, and no screen was opened. Where a page says "not verified", that is stated. Tables of endpoints, permissions and database columns were generated from the source files, not typed by hand.

## Who should read what

| You are | Start with | Then |
|---|---|---|
| Owner or decision maker | [Product overview](CREATIVE-PRODUCT-OVERVIEW.md) | [Limits and roadmap](CREATIVE-LIMITS-AND-ROADMAP.md) |
| Producer, project manager | [User guide](CREATIVE-USER-GUIDE.md) | [Business rules](CREATIVE-BUSINESS-RULES.md) |
| Client-service, account manager | [User guide](CREATIVE-USER-GUIDE.md), sections 2, 3, 6 and 9 | [Permissions matrix](CREATIVE-PERMISSIONS-MATRIX.md) |
| Finance | [User guide](CREATIVE-USER-GUIDE.md), sections 8 and 10 | [Business rules](CREATIVE-BUSINESS-RULES.md), sections 3 to 7 |
| Company administrator | [Admin and setup guide](CREATIVE-ADMIN-SETUP-GUIDE.md) | [Permissions matrix](CREATIVE-PERMISSIONS-MATRIX.md) |
| Developer | [Architecture](CREATIVE-ARCHITECTURE.md) | [API reference](CREATIVE-API-REFERENCE.md), [Data model](CREATIVE-DATA-MODEL.md) |
| Security reviewer, auditor | [Security and privacy](CREATIVE-SECURITY-AND-PRIVACY.md) | [Audit trail events](CREATIVE-OPERATIONS-RUNBOOK.md#4-audit-trail-events) |
| Tester | [Test and UAT plan](CREATIVE-TEST-PLAN.md) | [Business rules](CREATIVE-BUSINESS-RULES.md) |
| Operations | [Operations runbook](CREATIVE-OPERATIONS-RUNBOOK.md) | [Data model](CREATIVE-DATA-MODEL.md) |

## The documents

1. [Product overview](CREATIVE-PRODUCT-OVERVIEW.md): what Creative is for, its capabilities, how a job moves, how it fits the other modules.
2. [User guide](CREATIVE-USER-GUIDE.md): step-by-step for each task, by role.
3. [Admin and setup guide](CREATIVE-ADMIN-SETUP-GUIDE.md): turning the module on, roles, settings, first-day checklist.
4. [Permissions matrix](CREATIVE-PERMISSIONS-MATRIX.md): every endpoint against every permission, and the starting roles.
5. [Business rules](CREATIVE-BUSINESS-RULES.md): status rules, costing, profitability, retainers, revisions, freelancers, files, with worked examples and error codes.
6. [Data model](CREATIVE-DATA-MODEL.md): every table, column and constraint, and the migration order.
7. [API reference](CREATIVE-API-REFERENCE.md): all 107 endpoints, request notes, errors.
8. [Architecture](CREATIVE-ARCHITECTURE.md): module boundaries, layers, storage, jobs, extension points (including the deferred AI hook).
9. [Security and privacy](CREATIVE-SECURITY-AND-PRIVACY.md): tenant isolation, secret links, files, audit, personal information.
10. [Test and UAT plan](CREATIVE-TEST-PLAN.md): the automated tests that exist, what they cover, manual acceptance scripts, regression checklist.
10a. [Test data to key in](CREATIVE-TEST-DATA.md): exact values, expected results and attachments for every acceptance script (attachments are a separate zip).
11. [Operations runbook](CREATIVE-OPERATIONS-RUNBOOK.md): deployment and migration order, settings, scheduled jobs, audit events, troubleshooting.
12. [Limits and roadmap](CREATIVE-LIMITS-AND-ROADMAP.md): every known limit in one place, open decisions, suggested next work.
13. [Glossary](CREATIVE-GLOSSARY.md).
14. [Change log](CREATIVE-CHANGELOG.md): patch 0245 to 0271, one line each.
15. [Audit and build notes](CREATIVE-AUDIT-2026-12-01.md): the original audit and the detailed notes written with each patch. Where it differs from these pages, these pages are newer (for example, the profitability report now needs CREATIVE_FINANCE).

## How these were kept accurate

- Endpoint, permission and table pages come from `/api/v1/creative` controllers and `V*.sql` files by script. Re-generate them when code changes.
- Rules are copied from the pure rules classes (`Cre*Rules`) and the service tests that pin them.
- A statement that comes from inference rather than reading is marked "not verified".

## Standing caveat

No part of Creative has been compiled, run against a database, or opened in a browser in the environment where it was written. Before relying on any page for a go-live, run the checks in the [test plan](CREATIVE-TEST-PLAN.md), section 5.
