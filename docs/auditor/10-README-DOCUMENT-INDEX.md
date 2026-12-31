# External Audit and Auditor Practice — documentation set

> Names since 31 December 2026 (V1545): **External Audit** is shown as **Audit Readiness**, **Auditor Practice** as **Audit Firm**. The keys `externalaudit` and `auditpractice`, addresses and permissions did not change. The other documents here still use the old names.

Status as of 2026-12-10, after patch 0652. Platform: HandyFlow (Spring Boot 3.4.5 Modulith, Java 21, Postgres 16, React 19 + TypeScript).

## The two modules in one paragraph

**External Audit** (module key `externalaudit`, route `/external-audit`) is for a **business that is being audited**. It invites outside auditors, shares only what the business chooses to share, runs evidence requests and queries, tracks the business's own audit engagements, receives documents from its audit firm, and builds the audit pack. Java package `za.co.handyflow.platform.auditor`; front end `pages/external-audit/`, `pages/settings/AuditorAccessSection.tsx` and the auditor's own portal `pages/auditor-portal/`.

**Auditor Practice** (module key `auditpractice`, route `/auditor-practice`) is for an **audit firm**. It holds the firm, staff, client register, engagements, planning, evidence, workpapers, testing, reporting, file assembly, firm quality management and the records that go with them. Java package `za.co.handyflow.platform.auditpractice`; front end `pages/auditpractice/` and `pages/auditor-practice/AuditorPracticePage.tsx`.

The two sides meet in three places, all by consent: a **client link** (the business accepts a one-time code from the firm), **releases** (the firm sends issued documents to a linked business) and the **request bridge** (the firm's request list reaches the business's evidence requests inbox). A third party can also answer a **confirmation** from a one-time link without logging in.

## Which document do I read?

| I am… | Read |
|---|---|
| A partner or manager at an audit firm | 16 Firm user guide, then 20 Compliance position |
| Staff at a business being audited | 17 Business and auditor guide (part 1) |
| An external auditor using the portal | 17 Business and auditor guide (part 2) |
| Administering HandyFlow for a firm or business | 18 Administration and operations, 14 Security and access |
| A developer | 11 Architecture, 12 Data model, 13 API reference, 23 Developer guide |
| Testing or accepting a release | 19 Testing and acceptance |
| Reviewing risk, legal or data protection | 14, 20, 22 |
| Planning what to build next | 02 Gap register, 03 Open decisions, 05 and 06 scans, 22 Known limits |

## The set

| # | Document | What it is | How it is kept true |
|---|---|---|---|
| 01 | Current state (2026-12-09) | The first read-only audit of the business side. **Historical**: its "does not exist" list is out of date. | Not updated |
| 02 | Gap register and roadmap | What is missing and the planned order | Hand written |
| 03 | Open decisions | Questions only the owner can answer | Hand written |
| 04 | Changelog | One entry per patch (0573 to 0652), with tests and honest limits | Appended by every patch |
| 05, 06 | Market and industry scans | Competitor and practice scans; planning labels only | Dated documents |
| 10 | This index | | Hand written |
| 11 | Architecture | Packages, boundaries, request flow, cross-firm services, jobs | Hand written |
| 12 | Data model | Tables, migrations, database rules | **Generated** from migrations plus a hand-written area guide |
| 13 | API reference | Every route with its authority | **Generated** from controllers |
| 14 | Security and access | Permissions, roles, isolation, tokens, logs | Hand written, checked against code |
| 15 | Workflows and states | Every status list and what moves it | Hand written, statuses taken from database checks |
| 16 | Firm user guide | Task by task for the audit firm | Hand written |
| 17 | Business and auditor guide | Task by task for the audited business and the auditor | Hand written |
| 18 | Administration and operations | Setup, flags, jobs, migrations, runbooks | Hand written |
| 19 | Testing and acceptance | Test inventory, commands, manual scripts, sign-off | Hand written |
| 20 | Compliance position | What the product does and does not claim | Hand written |
| 21 | Glossary | Terms and abbreviations | Hand written |
| 22 | Known limits and risks | Every stated limit in one place, with a severity | Consolidated from 04 |
| 23 | Developer guide | Conventions, how to add a feature, how to regenerate 12 and 13 | Hand written |

## Ground rules that apply to everything in this set

1. Every feature is **off by default or behaviour preserving**.
2. **No legal or standards conformity claim.** Standards names (ISA, ISQM, IRBA, CIPC, POPIA and so on) are planning labels. Counsel or the firm's technical partner confirms them.
3. **No second general ledger.** Trial balances, journals and statement lines are audit working copies.
4. **Signed, approved, issued or published records are never edited in place.**
5. The **client portal never sees firm workpapers.**
6. Internal Audit findings stay private to the business unless it shares them, one at a time.
7. **The firm writes its own** letters, reports, methodology and templates. Nothing here supplies standard wording.
8. **AI is paused** on this product by the owner's instruction. Nothing in either module calls an AI service.
9. No prices, tiers or limits are invented. The catalogue price for both modules is 0 until the owner decides.

## What was run and what was not

Run in the build workspace: pure rules classes, the tenant-scope test, the bean-name test, front-end tests (278 in the firm area at 0652), `tsc`, and every migration twice on a scratch Postgres with each refusal exercised. Run by the owner: `mvn spring-boot:run` (the app started, Flyway reached v1256) and a full `mvn test` (5794 tests, 6 failures, none in these modules; see 19). **Not run by anyone yet**: endpoint calls as a user of another tenant, the manual screen checks listed in 19, real email delivery, and the zip and file download on a real engagement.
