# Accountant module: changelog

Every patch of the Accountant upgrade, in the order they must be applied, with the migration each one carries and where the detail is written. The running narrative of what was found and why is in [ACCOUNTANT-AUDIT-AND-UPGRADE-PLAN.md](ACCOUNTANT-AUDIT-AND-UPGRADE-PLAN.md); this file is the index.

Migrations are never edited once applied. The next free number is **V1095**.

| Patch | Migration | What changed | Rules in |
|---|---|---|---|
| 0347 | V1081 | Workpaper review controls: separation of duties, sign-off permission, reasons, locking, audit note | 06 s11 |
| 0348 | V1082 | `ACCOUNTANT_WRITE` split into 14 domain permissions (nobody's access changed) | 05 |
| 0349 | | Postings that cannot be built are queued, not silent; payments keyed by id; portal deadline lookup tenant-scoped | 06 s4 |
| 0350 | | "Needs attention" screen (read-only) | 06 s14.1 |
| 0351 | | Docs only: the 14 split permissions listed in the IAM E6 manifests | 05 s3 |
| 0352 | | "Not posted to ledger" flag on fee notes | 06 s4 |
| 0353 | | Portal client, fee note, payment and deadline reads scoped to the grant's tenant | 06 s16 |
| 0354 | | "Not posted" badge on the outstanding list; period reopen check | 06 s5 |
| 0355 | V1083 | `ACCOUNTANT_READ` split into five area permissions; role templates | 05, ROLE-TEMPLATES |
| 0356 | | Service tests for journals and fee notes | 10 |
| 0357 | V1084 | Close and reopen a client's accounting month | 06 s5.2 |
| 0358 | | WIP, debtors, fee notes and journals hidden without `FINANCE_READ` | 05 s8 |
| 0359 | V1085 | Client groups | 06 s1.2 |
| 0360 | | Group filter and group badge | 07 |
| 0361 | | Suggested client risk rating | 06 s10.1 |
| 0362 | | One statement for a client group, with ageing | 06 s1.2 |
| 0363 | V1086 | Ownership and director links between clients | 06 s1.3 |
| 0364 | V1087 | Daily snapshots and trends on Needs attention | 06 s14.2 |
| 0365 | | Docs only: decisions on VAT, tax rules, sensitive permissions, PEP profile and risk sign-off | 12 |
| 0366 | V1088 | Versioned tax rules with a named-practitioner approval gate | 06 s7 |
| 0367 | V1089 | Tax invoices and credit notes as separate immutable documents, off by default | 06 s8 |
| 0368 | | Guarded scripts to retire `ACCOUNTANT_WRITE` and `ACCOUNTANT_READ` | 05 s5, 08 |
| 0369 | V1090 | Client engagement lifecycle with readiness checks and partner override | 06 s1.5 |
| 0370 | | Document checklist per client and year | 06 s12.2 |
| 0371 | V1091 | Branches for multi-office practices | 06 s1.4 |
| 0372 | V1092 | Usage metering (counts only, no limits) | 06 s15 |
| 0373 | V1093 | Structured FICA risk profile, PEP checks per linked person | 06 s9.2 |
| 0374 | V1094 | Versioned client-risk rules with approval history | 06 s10.2 |
| 0375 | | Docs only: V1092 to V1094 run on PostgreSQL 16 | Plan |
| 0376 | | Screen polish: shared look, focus, labels, dark mode | 02 |
| 0377 | | Fix `ResourceNotFoundException` calls | |
| 0378 | | Fix generic Mockito stubbing in a finance visibility test | 10 |
| 0379 | | Explicit bean names for `BranchService` and `UsageService`; `BeanNameClashTest` | 11 |
| 0380 | | This documentation suite, the reference generator, and the role-template addendum | |
| 0381 | | Printed documents redesigned on the shared OpenHTMLtoPDF renderer: invoice / tax invoice / fee note, credit note, client and group statements, receipt, engagement letter, trial balance; fee-note email attaches the PDF; OpenPDF generator removed | 16 |
| ACCT-34 | V1124, V1125 | Write-off has its own permission (ACCOUNTANT_FEE_WRITEOFF, given to everyone with ACCOUNTANT_SIGNOFF). The approved DEADLINES rule set now drives EMP201 day, VAT due rule, EMP501 dates and ITR12/ITR12T closing dates (lines of `key = value`, format in `DeadlineSettings`). Public holidays 2033 to 2036. Time tab: one request for all unbilled time and a search picker. | |

Section numbers (`s7`, `s15`) refer to the numbered sections of [06-BUSINESS-RULES.md](06-BUSINESS-RULES.md) or the file named in the column. If a section number drifts, search that file for the feature name.

## Notes

- Patch numbers 0351, 0365, 0375 and 0380 carry documentation only. 0349, 0350 and 0352 to 0354 carry no migration; 0351 and 0365 are not in the plan's numbered sections because they record decisions.
- Migrations V1081 to V1094 were applied on a fresh start of the application on 2026-12-03 (168 seconds, Hibernate validation passed, login worked). V1092 to V1094 were also run directly on PostgreSQL 16.
- The first start-up after patch 0378 failed with a duplicate bean name for `branchService`; patch 0379 fixed it and added a test so it cannot return. See [11-DEVELOPER-GUIDE.md](11-DEVELOPER-GUIDE.md) section 3, "Mistakes that have already happened once".
- What was **not** run in the build environment: tests that need Mockito or a Spring context, and the SQL inside services against a live application. See [10-TESTING.md](10-TESTING.md).

## How to keep this file current

Add one row per patch, in the same commit. Take the migration number from `platform/src/main/resources/db/migration`. Then run `python3 docs/accountant/tools/generate-reference.py` so the generated documents follow.
| 1025 | V1513 | Accountant becomes a paid module: catalogue row at R0 (repeatable), ACTIVE tenant rows for practices that already hold a profile or clients, removed from the always-on list (server `ModuleRules`, web `moduleRules.ts`) and from the report-only guard list. Enforcement stays off until switched on per module. | |
| 1026 | | Fee notes: the same-client / still-unbilled check on time entries moved into `FeeNoteRules.checkTimeEntry` (same 400 codes, now tested), and the entries are read with a row lock so two fee notes asked for at once cannot bill the same time twice (audit ACT-01). No migration, no behaviour change otherwise. | |
| 1027 | | Portal: the one shared access check (`requireAccess`) now also requires the client to belong to the practice named on the grant, so every portal endpoint is scoped to practice and client even if a grant row were wrong. Source-text tests (`AccountantPortalScopeTest`) pin the practice-scoped lookups and the draft-fee-note rule. No migration; no change for correct data. | |
| 1028 | | Added `docs/accountant/tools/check-sql-against-schema.py` (read-only EXPLAIN of every literal Accountant SQL string and a check of every mapped entity column against a real schema) and a note in 10-TESTING.md. First run: no errors. No code change. | |
| 1033 | | Found by running the application: the Warehousing dispatch list failed with "could not determine data type of parameter $2". Six SQL strings (Dispatch, Dock, Tariff x2, Cost centres, Lease signing) used a bare `? IS NULL`; each now has a cast. New NullParameterTypesTest guards the pattern. | |
