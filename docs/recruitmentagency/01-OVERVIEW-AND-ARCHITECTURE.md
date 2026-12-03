# Recruitment Agency: overview and architecture

Status at 3 December 2026. Source of truth for behaviour is the code; this document says where things are and why they are shaped as they are.

## 1. What the module is

A multi-tenant module for **private employment agencies** (South African: registered under the Employment Services Act). One tenant is one agency. It covers the whole agency day:

| Area | What it does |
|---|---|
| Clients | Client companies the agency recruits for: profile, contacts, activity log, agreements (terms, retainer, exclusive or contingent mandates), fee terms, performance overview |
| Roles (requisitions) | Open positions with a full brief, advert wording check, visibility to candidates, replacement roles after a failed guarantee |
| Candidates | The agency's talent pool: profile, CV, consent, filters, saved searches, best matches, assessments, interviews, messages, client feedback, one history timeline |
| Pipeline | Application (considered) → screening → shortlist → submission to client (placement) → client review / interview / offer → placed → guarantee |
| Interviews | Booking, clash warnings, email and calendar invites, reminders, candidate confirm/decline link, SMS, structured results |
| Billing | Placement-fee invoices, payments, credit notes, refunds, ledger journals, overdue handling |
| Temp staffing | Assignments, weekly timesheets, Sunday and holiday premiums, client sign-off, approval, invoicing, schedule PDF, payroll export |
| Portals | **Client portal** (roles, submitted candidates, feedback, timesheets, invoices) and **candidate portal** (own details, consent, open roles, applications, CV, erasure request) |
| Compliance | Consent records, agreements, submission gating, CV access trail, erasure workflow, wording checks, registration number |
| Reporting | Dashboard "needs attention", pipeline board, eight reports with CSV |

It is *not* an applicant tracking system for one employer: that is the separate **Recruiter** module. The two do not share code (see section 4).

## 2. Who uses it

| Person | Where | Typical permissions |
|---|---|---|
| Recruiter / consultant | Agency screens | `RECRUITMENTAGENCY_MANAGE` (includes candidate read, CV, placement manage) |
| Agency owner / admin | Agency screens, settings, audit | `RECRUITMENTAGENCY_ADMIN` |
| Billing / finance | Billing, temps approval | `RECRUITMENTAGENCY_BILLING_MANAGE` |
| Read-only staff | View roles, clients, reports | `RECRUITMENTAGENCY_READ` |
| Client contact | Client portal | Portal login plus an active grant for the client |
| Candidate | Candidate portal; interview reply link | Portal login plus an active candidate grant; or the secret link |

Details: `05-SECURITY-AND-PERMISSIONS.md`.

## 3. Technology

| Layer | Technology |
|---|---|
| Backend | Spring Boot 3.4.5, Java, **Spring Modulith** application module `recruitmentagency`, JPA/Hibernate (`ddl-auto: validate`), Flyway, PostgreSQL |
| Frontend | React + TypeScript (Vite), pages in `handyflow-web/src/pages/recruitment-agency*` |
| Files | The shared **Evidence** module stores CVs, signed agreements, assessment files, logos (`sourceModule = recruitmentagency`) |
| Ledger | The **Accounting** module receives journals (invoice, payment, credit note, refund); failures go to the posting-problems queue |
| Email / SMS | Shared `EmailService` (SMTP) and `SmsService` (BulkSMS when `sms.enabled=true`, otherwise logged only) |
| Scheduling | Spring `@Scheduled` with a shared `SchedulerLease` so only one instance runs a sweep |
| Tenancy | `TenantContext` from the signed-in token; every repository query is filtered by `tenant_id` |

## 4. Module boundary

`package-info.java` declares the allowed dependencies: `shared`, `identity`, `billing`, `evidence`, `accounting`. The module may **not** use `recruiter`, `invoicing` or any other business module. Where the Recruiter module has a good pattern (consent, retention, scheduler lease, CV trail), the agency module has its own copy, adapted for many clients.

```
 React app ──HTTP──▶ api/ (25 controllers)  ──▶ application/internal (36 classes: services, schedulers, mail and SMS)
                                                      │
                                    domain/model (56: entities + pure rule classes)
                                    domain/repository (26 Spring Data repositories)
                                                      │
                                      PostgreSQL (26 reca_* tables)      Evidence · Accounting · Email · SMS
```

Package layout under `za.co.handyflow.platform.recruitmentagency`:

| Package | Contains |
|---|---|
| `api` | REST controllers: `@PreAuthorize`, `featureGuard.requireModule("recruitmentagency")`, `ApiResponse` wrapping. No business rules |
| `application.internal` | Services (`@Transactional`), schedulers, mail/SMS services, the CV text extractor |
| `domain.model` | JPA entities (`RecAgency*`) and **pure rule classes** (`*Rules`, `*Math`) with no Spring or database: validation, state transitions, scoring, formatting |
| `domain.repository` | Spring Data repositories with explicit tenant-scoped queries |
| `dto` | Request/response records grouped in holder classes (`FeedbackDtos`, `TempDtos`, …) |

### Design rules the code follows

1. **Rules live in pure classes** so they can be unit-tested without a database (for example `RecAgencyPlacementRules`, `RecAgencyFeeRules`, `RecAgencyTempRules`, `RecAgencyMatchMath`).
2. **Tenant first.** A record of another agency looks like it does not exist (404), never "forbidden".
3. **Append-only history** for things that are evidence: consent (withdrawn, never edited), messages, client feedback, stage history, the CV access trail.
4. **Freeze at the moment of decision.** Placement fee percentage and source, temp week amounts at approval, the CV/consent/agreement at submission are stored, not recomputed.
5. **Personal data is cleared on erasure, rows stay** so reports and invoices keep their history.
6. **Nothing automatic changes a candidate's stage.** Assessment fails, interview "no" and client feedback are information; a recruiter decides.
7. **Money is posted, failures are visible.** Ledger posting problems go to Accounting's queue; a mail failure never undoes a saved record.
8. **Applied migrations are never edited.** Entities must match the schema exactly (`validate`).

## 5. Main flows

### 5.1 Permanent placement

```
Candidate added ─▶ consent recorded ─▶ Application (APPLIED) ─▶ SCREENING ─▶ SHORTLISTED
      ▲                                                                           │
 (or applies in the                                         submit (consent + agreement checks)
  candidate portal)                                                               ▼
                       Placement SUBMITTED ─▶ CLIENT_REVIEW ─▶ CLIENT_INTERVIEW ─▶ OFFERED ─▶ PLACED (mark placed)
                                                                                                    │
                          fee % and guarantee days frozen ◀── agreement ▶ client rate ▶ agency default
                                                                                                    ▼
                                         Invoice (DRAFT → SENT → PARTIAL/PAID) ─▶ guarantee period ─▶ COMPLETED
                                                                                         │ failed
                                                                              FAILED_GUARANTEE ─▶ credit note / refund / replacement search
```

### 5.2 Temp staffing

```
Assignment (pay rate, bill rate, thresholds, premiums)
   ─▶ weekly timesheet DRAFT ─▶ SUBMITTED ─▶ [client confirms or disputes in portal] ─▶ APPROVED (amounts frozen)
   ─▶ Invoice every approved unbilled week for a client (one draft invoice) ─▶ schedule PDF
   ─▶ Payroll export CSV (gross pay by week)
```

### 5.3 Candidate privacy lifecycle

```
Consent recorded (24 months by default, max 60) ─▶ used for submission gating ─▶ expires or is withdrawn
Candidate portal: update own details, withdraw consent, download data, request erasure
Agency: complete erasure (details cleared, CV removed, login ended) or refuse with a reason
```

## 6. Screens and routes

| Route | Screen |
|---|---|
| `/recruitment-agency/dashboard` | Needs your attention, work/money/compliance tiles |
| `/recruitment-agency/pipeline` | Board of everyone in play |
| `/recruitment-agency/roles` (`?role=<id>`) | All roles; opening one shows applications, submissions, interviews, matches |
| `/recruitment-agency/candidates` | Pool with views, filters, saved searches, erasure requests; candidate page |
| `/recruitment-agency/clients` (`?client=<id>`) | Clients; client page: Overview, Roles, Placements, Agreements, Invoices, Contacts, Activity, Portal access |
| `/recruitment-agency/temps` | Waiting for approval, ready to bill, assignments, temp invoices, payroll export |
| `/recruitment-agency/billing` | Invoices across clients |
| `/recruitment-agency/reports` | Eight reports |
| `/recruitment-agency/settings` | Agency profile and submission settings |
| `/recruitment-agency/portal/*` | Client portal (login, accept invite, home, client detail) |
| `/recruitment-agency/candidate-portal/*` | Candidate portal (login, accept invite, home) |
| `/interview-reply/<token>` | Public interview confirm/decline page (`InterviewReplyPage.tsx`) |

## 7. Background jobs

| Job | When | What | Guard |
|---|---|---|---|
| Guarantee sweep (`RecAgencyGuaranteeScheduler`) | Daily 06:00 Africa/Johannesburg | Completes placements whose guarantee period has ended, per tenant in its own transaction | `SchedulerLease` (30 min) |
| Interview reminders (`RecruitmentAgencyInterviewReminderScheduler`) | Five past each hour, sends only 07:00 to 20:00 SAST | Reminder email for invited, booked interviews 2 to 24 hours away | `SchedulerLease` (10 min) |
| Skill key backfill (`RecAgencySkillKeyBackfill`) | At application start | Fills `skill_keys` for candidates saved before V1074, batches of 500; safe to repeat | none needed |

## 8. External effects

| Effect | Trigger | Failure behaviour |
|---|---|---|
| Email: portal invites, interview invite / new time / cancel / reminder, apply notifications, decline alert, client-feedback alert | User action or scheduler | Record is kept; screen says it was not sent |
| SMS: interview text | Only when a recruiter presses **Send text** | Logged-only when `sms.enabled=false` |
| Ledger journals | Invoice generated, payment, credit note, refund | Goes to Accounting posting-problems queue |
| Evidence files | CV, signed agreement, assessment file, logo | Upload error shown |

## 9. Configuration at a glance

Full list in `09-ADMIN-AND-OPERATIONS.md`: module switched on for the tenant, permissions granted, `app.frontend.url`, `sms.enabled` and BulkSMS credentials, mail server, Agency settings (name, email, registration numbers, default fee, submission checks), chart of accounts codes for the journals, a linked bank account.
