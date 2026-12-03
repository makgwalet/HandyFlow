# Recruitment Agency: security and permissions

## 1. Authentication

| Audience | How they sign in | Credential |
|---|---|---|
| Agency staff | The normal HandyFlow login | Platform JWT with the tenant and authorities |
| Client contact | Client portal login (`/recruitment-agency/portal/login`), registered from an emailed invite | Portal user + active `reca_portal_access_grants` row for the client |
| Candidate | Candidate portal login, registered from an emailed invite (7 days, only for the email on the candidate record) | Portal user + active `reca_candidate_portal_grants` row |
| Candidate (no login) | Secret interview-reply link | The token in the link; one interview, one answer |

Public (no sign-in) endpoints: client portal register and login, candidate portal register, and the two interview-reply endpoints (`GET`/`POST /public/interview-reply/{token}`). They are permitted in `SecurityConfig` and rate limited in `RateLimitFilter`:

| Limit | Rule |
|---|---|
| Client portal register | 5 per hour per address range |
| Candidate portal register | 5 per hour per address range |
| Client portal login | 10 per 10 minutes |
| Interview reply | Pattern limit on `/public/interview-reply/**` |

## 2. Authorities

Defined in migrations V230 (READ/MANAGE/ADMIN) and V1057 (the finer ones). Rows are in the permission catalogue with a sensitivity label, and granted to roles that already held MANAGE or ADMIN so nobody lost access.

| Authority | Meaning | Sensitivity | Granted by default to |
|---|---|---|---|
| `RECRUITMENTAGENCY_READ` | See roles, clients, applications, reports, interviews of a role | – | read roles |
| `RECRUITMENTAGENCY_MANAGE` | Create and change agency data (clients, roles, candidates, agreements, consent, interview booking set-up, assessments, settings) | – | manage roles |
| `RECRUITMENTAGENCY_ADMIN` | Everything, including the CV audit trail | – | admin roles |
| `RECRUITMENTAGENCY_CANDIDATE_READ` | Search and view candidates; read interviews, messages, assessments, feedback, timeline, matches | SENSITIVE | READ, MANAGE, ADMIN roles |
| `RECRUITMENTAGENCY_CV` | Open, replace and read CVs (reading for suggestions counts as opening) | SENSITIVE | MANAGE, ADMIN |
| `RECRUITMENTAGENCY_PLACEMENT_MANAGE` | Applications, submissions, stage moves, mark placed, guarantee failure, interviews, messages, temp capture | SENSITIVE | MANAGE, ADMIN |
| `RECRUITMENTAGENCY_BILLING_MANAGE` | Invoice, send, payments, credit notes, refunds, temp approval and invoicing, payroll export | FINANCIAL | MANAGE, ADMIN |
| `RECRUITMENTAGENCY_AUDIT` | See who opened or replaced CVs (`GET /candidates/{id}/cv-access`) | SENSITIVE | ADMIN only |
| `PORTAL_USER` | Portal login (client or candidate), always combined with a grant check in the service | – | portal users |

`RECRUITMENTAGENCY_ADMIN` is accepted on every agency endpoint. The exact authority per endpoint is in `04-API-REFERENCE.md`; each controller has a reflection-based `*PermissionsTest` that fails the build if an endpoint loses its `@PreAuthorize`.

### Separation of duties

| Action | Who | Why |
|---|---|---|
| Capture and submit temp hours | Placement manage | |
| Approve or send back temp hours; payroll export | Billing manage | The person who captures hours is not automatically the one who approves them |
| Record a refund, credit note, payment | Billing manage | Money |
| Read CV access trail | Audit (admin only) | Who looked at personal data |

## 3. Tenant isolation

1. `TenantContext.getTenantIdAsObject()` is the only source of the tenant for agency endpoints; it comes from the signed-in token.
2. Every service lookup uses `findByTenantAndId(tenant, id)`; another tenant's record is a 404.
3. Portals take the tenant from the **grant**, never from the request: `findActiveGrant(portalUserId, clientId|candidateId)`. A portal user cannot reach a client or candidate without an active grant. Revoking the grant stops access on the next request.
4. A client portal week or placement is only reachable if it belongs to that client; anything else looks like it does not exist.
5. `FeatureGuard.requireModule("recruitmentagency")` on every agency controller. *Known gap:* the portal controllers are on the "no module guard" allow-list (audit F13), so a client can still use its portal after the agency's subscription ends. See `11-KNOWN-GAPS-RISKS-AND-ROADMAP.md`.

## 4. Data exposed to portals

| To the client | Never |
|---|---|
| Role title, status, count; candidates put forward (name, stage); temp week hours per day and the recruiter note; invoices; the client's own feedback | Internal notes, scores, other clients, candidate contact details, pay and bill rates, amounts on timesheets, assessments, other candidates in the pool |
| **To the candidate** | **Never** |
| Own details and consents; roles shown to candidates (title, location, type, short text); own applications as plain statuses | Client name, salary, the agency's description and notes, scores, screening notes, other candidates |
| **Public interview-reply page** | **Never** |
| Role title, time, how, who with, the candidate's own answer | The client's name, anything about other interviews |

## 5. Personal data protections

| Control | Where |
|---|---|
| CV open/replace/read logged (`reca_cv_access_log`), readable by Audit | V1057, `RecruitmentAgencyCandidateProfileService`, `CvReadService` |
| Scoped evidence download, correct filename and type, `nosniff` | CV and assessment file downloads |
| Do-not-contact candidates: never emailed, texted, booked, invited, submitted | Interview, portal, submission services |
| Erased candidates: not listed, cannot be edited, booked, invited, given feedback or commented on | All services check status `ERASED` |
| Field exclusions: no ID number, date of birth, race, gender, marital status | Candidate data model; CV reader never suggests them |
| Profile link must be `http(s)://` | Candidate profile rules (prevents script URLs) |
| Defused CSV cells (`=`, `+`, `-`, `@`) | `RecAgencyCsv` |
| Reply token: random, unguessable, 404 for unknown/short/erased | `RecruitmentAgencyInterviewReplyService` |
| GET on the reply link changes nothing | Mail scanners open links; only POST answers |

## 6. Concurrency and money safety

| Risk | Control |
|---|---|
| Two people editing a record | Optimistic `version` on requisition, candidate, placement, invoice |
| Double payment | Idempotency key per payment; row lock; no payment unless invoice sent; no overpayment; no payment while a credit note is pending |
| Double placement | Row lock on the placement; once only; role must be OPEN or ON_HOLD |
| Billing a temp week twice | Weeks are locked while the invoice is made and stamped with the invoice id |
| Two instances running a sweep | `SchedulerLease` |

## 7. Review checklist for changes

- New endpoint: `@PreAuthorize`, `featureGuard.requireModule`, tenant from `TenantContext` or a grant, a `*PermissionsTest` entry.
- New table: `tenant_id`, index on how it is searched, erasure behaviour decided, added to the erasure service if it holds personal data.
- New email or SMS: never to erased or do-not-contact candidates; never name the client to a candidate; failure must not lose the record.
- New public endpoint: `SecurityConfig` permit, `RateLimitFilter` limit, same 404 for every bad token, GET must not change state.
