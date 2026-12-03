# Recruitment Agency module: documentation

Complete documentation for the `recruitmentagency` module (backend `za.co.handyflow.platform.recruitmentagency`, tables `reca_*`, frontend `handyflow-web/src/pages/recruitment-agency*`). Status at **3 December 2026**, migrations up to **V1080**.

## Read this first

The backend code written after patch 0320 has **not been compiled or run in a full build**, and most screens have not been clicked through. Start with `10-TESTING-AND-QA.md` section 1 and 5, then `11-KNOWN-GAPS-RISKS-AND-ROADMAP.md`. Items marked **REVIEW** in `06` need an employment lawyer or information officer.

## Which document do I need?

| I am… | Read |
|---|---|
| New to the module | `01-OVERVIEW-AND-ARCHITECTURE.md`, then `02-FUNCTIONAL-REFERENCE.md` |
| A recruiter or billing clerk | `07-USER-GUIDE.md` |
| Setting up or running it | `09-ADMIN-AND-OPERATIONS.md` |
| Supporting a client or candidate | `08-PORTALS-GUIDE.md` |
| A developer changing code | `01`, `03`, `04`, `05`, `10` and the changelog |
| Reviewing security or privacy | `05-SECURITY-AND-PERMISSIONS.md`, `06-COMPLIANCE-POPIA-AND-LABOUR-LAW.md` |
| Testing or accepting a release | `10-TESTING-AND-QA.md` (includes a 38-step acceptance script) |
| Deciding what to build next | `11-KNOWN-GAPS-RISKS-AND-ROADMAP.md`, `12-DECISIONS-AND-GLOSSARY.md` |
| Looking for what changed and when | `RECRUITMENT-AGENCY-CHANGELOG.md` |
| Looking for the original review | `RECRUITMENT-AGENCY-AUDIT-2026-12-02.md` |

## The set

| File | Contents | Kept up to date by |
|---|---|---|
| `01-OVERVIEW-AND-ARCHITECTURE.md` | Scope, users, technology, module boundary, packages, design rules, main flows, routes, jobs, external effects | by hand |
| `02-FUNCTIONAL-REFERENCE.md` | Every business rule by feature, with lifecycle tables | by hand |
| `03-DATA-DICTIONARY.md` | 26 tables, 449 columns, relationships | **generated** |
| `04-API-REFERENCE.md` | 154 endpoints with the permission each needs | **generated** |
| `05-SECURITY-AND-PERMISSIONS.md` | Authentication, authorities, tenant isolation, portal exposure, money safety, review checklist | by hand |
| `06-COMPLIANCE-POPIA-AND-LABOUR-LAW.md` | Laws, POPIA mapping, wording check, temp pay rules, legal review items, evidence the agency can produce | by hand |
| `07-USER-GUIDE.md` | Staff how-to by task, common messages | by hand |
| `08-PORTALS-GUIDE.md` | Client portal, candidate portal, interview reply link | by hand |
| `09-ADMIN-AND-OPERATIONS.md` | Switching on, configuration, deployment, jobs, monitoring, troubleshooting | by hand |
| `10-TESTING-AND-QA.md` | Test status and inventory, risks, UAT script, regression packs | by hand |
| `11-KNOWN-GAPS-RISKS-AND-ROADMAP.md` | Audit status, ranked risks, features not built, next steps | by hand |
| `12-DECISIONS-AND-GLOSSARY.md` | 22 design decisions and the glossary | by hand |
| `RECRUITMENT-AGENCY-CHANGELOG.md` | One section per phase | by hand, every patch |
| `RECRUITMENT-AGENCY-AUDIT-2026-12-02.md` | Original audit (historical) | not updated |
| `tools/generate_reference_docs.py` | Rebuilds `03` and `04` from the code | – |

## Keeping the documentation true

1. After any change to a controller or migration, regenerate:
   `python3 docs/recruitmentagency/tools/generate_reference_docs.py` (from the repository root), and commit the result.
2. Every patch adds a phase to the changelog (what, how it works, who can do it, erasure behaviour, what is not covered, next free migration).
3. When a rule changes, change `02` and, if it touches the law, `06`. When a risk is closed or found, change `11`.
4. When a screen or message changes, change `07` or `08`.
5. If a number in a document (endpoints, tables, tests) disagrees with the code, the code is right: regenerate or correct the document.

## Facts to keep in mind

- Module key `recruitmentagency`; catalogue row from V1058; next free migration **V1081**.
- Permissions: `RECRUITMENTAGENCY_READ`, `MANAGE`, `ADMIN`, `CANDIDATE_READ`, `CV`, `PLACEMENT_MANAGE`, `BILLING_MANAGE`, `AUDIT`; portals use `PORTAL_USER` plus a grant.
- Public endpoints (no sign-in): client portal register and login, candidate portal register, interview reply (GET and POST).
- Scheduled jobs: guarantee sweep (daily 06:00 SAST), interview reminders (hourly, sends 07:00–20:00 SAST), skill key backfill (start-up).
- `app.frontend.url` **must** be set or emails and texts have no links.
