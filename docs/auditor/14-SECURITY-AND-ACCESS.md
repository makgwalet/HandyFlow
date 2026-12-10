# 14 — Security and access

This document states what the code enforces. Where something was **not verified**, it says so. It is not a security certification.

## 1. Who can be in the picture

| Actor | How they sign in | What they can reach |
|---|---|---|
| Firm staff | Normal HandyFlow login for the firm's tenant | The firm's own data, by `AUDITPRACTICE_*` permission |
| Business staff | Normal HandyFlow login for the business's tenant | The business's own External Audit screens, by `EXTERNAL_AUDIT_*` permission |
| External auditor | Auditor portal login (`PortalUser`, authority `PORTAL_USER`), created from an emailed invite | Read-only, only the businesses that granted access, only while the grant and engagement are live, only what was shared |
| Third party (bank, debtor, creditor, lawyer) | None. One-time link token | One confirmation page: see the question, give one answer |
| Anonymous | None | Nothing, except the portal register and login routes and the confirmation page |

## 2. Permissions

### Firm side (module `auditpractice`)

| Permission | Meaning | Typical use |
|---|---|---|
| `AUDITPRACTICE_READ` | See the firm's records | All firm staff |
| `AUDITPRACTICE_MANAGE` | Create and change engagement records, run releases, read the access log, export an engagement, read and write security incidents | Managers, partners, administrators |
| `AUDITPRACTICE_ADMIN` | Change the firm profile and staff | Firm owner and administrator |

Granted by V1203 to the ADMIN role of every business (the module still has to be on). Anything that needs more than read says so in the API reference (13). Rules that are stricter than the permission, because the data is sensitive:

- Reading and writing **security incidents**: manage or admin.
- **Access log** list: manage or admin. Posting an export report: read (the time report needs manage).
- **Engagement export** (zip): manage or admin, and includes irregularity matters.
- **Irregularities** and **management letters**: manage.

### Business side (module `externalaudit`)

| Permission | Meaning |
|---|---|
| `EXTERNAL_AUDIT_READ` | See the External Audit screens |
| `EXTERNAL_AUDIT_MANAGE` | Answer evidence requests and queries, raise requests |
| `EXTERNAL_AUDIT_SHARE` | Share or withdraw evidence and control exceptions |
| `EXTERNAL_AUDIT_ENGAGEMENT_MANAGE` | Create, change, start, complete and archive the business's engagements |
| `EXTERNAL_AUDIT_INVITE` | Invite, resend, re-date and revoke auditors; start, accept and end a firm link; allow or stop releases and requests |

Endpoints also still accept the legacy Internal Audit permissions (`AUDIT_MANAGE`, `AUDIT_ADMIN`, `AUDIT_EXTERNAL_SHARE`), as V1202 copied access across. **Retiring those from roles is safe for External Audit** because V1202 granted the new ones to whoever had the old.

### Firm roles (16)

`FIRM_OWNER`, `FIRM_ADMINISTRATOR`, `MANAGING_PARTNER`, `QUALITY_MANAGEMENT_PARTNER`, `ENGAGEMENT_PARTNER`, `ENGAGEMENT_MANAGER`, `AUDIT_SUPERVISOR`, `SENIOR_AUDITOR`, `AUDIT_ASSOCIATE`, `INDEPENDENT_REVIEWER`, `TECHNICAL_SPECIALIST`, `IT_AUDIT_SPECIALIST`, `TAX_SPECIALIST`, `DATA_ANALYST`, `ENGAGEMENT_ADMINISTRATOR`, `READ_ONLY_INSPECTOR`.

Firm roles are **labels on `ap_members`**. They do not change what the API allows: the API checks only `AUDITPRACTICE_*`. Roles are used in two places: the reminder email goes to FIRM_OWNER, FIRM_ADMINISTRATOR and MANAGING_PARTNER; and "partner or manager on the engagement" comes from `ap_engagement_team`. **`READ_ONLY_INSPECTOR` does not restrict anything yet** (known limit L-04). To make an inspector read-only today, give the user `AUDITPRACTICE_READ` only.

## 3. Tenant isolation

| Control | Where | Enforced by |
|---|---|---|
| Tenant from the login only | Controllers use `TenantContext` | Convention, reviewed |
| `tenant_id` in every statement | `AuditPracticeTenantScopeTest` scans the listed services; any `jdbc.query/update/queryForObject` or `count(` without `tenant_id` fails the build | Test |
| Engagement belongs to firm | Services check before every engagement-scoped read or write | Code |
| Cross-firm services | Six, listed in 11 §4 | Code review |
| Business side | JPA queries by `tenantId`; portal checks the grant per business | `AuditorPortalIsolationTest` (15 tests) |

**Not verified:** an endpoint-level test that logs in as a user of tenant B and calls tenant A's ids (finding F7 still open for the firm side). The scope test proves the SQL text, not behaviour.

## 4. The auditor portal

- Invite: 32 random bytes, valid 7 days, stored as a token on the grant. Registration needs the token. An auditor who already has a portal account accepts a second invite by logging in (0573).
- Grant: default 90 days, maximum 366. States PENDING, ACTIVE, REVOKED. Business can re-date, resend and revoke. "Last seen" is recorded.
- Engagement scope (0574, 0631): a grant can be limited to one engagement; access works only while that engagement is ACTIVE.
- Sharing: evidence, control exceptions and Internal Audit findings reach an auditor only after the business shares each item, with a reason. One live share per item. Withdrawing keeps history. A share can be limited to one engagement. Findings must also be CLOSED and marked shared.
- Read-only: the portal can raise requests and queries and answer or approve in a request; it cannot change business records.
- Audit trail: each portal view and request or query action is recorded through `AuditTrailFacade`.
- **Not verified:** login rate limit, lockout, MFA, token lifetime and refresh for portal users. `PortalUser` is shared by every portal type keyed by email (F6).

## 5. Links, codes and tokens

| Item | Format | Stored as | Lifetime | Abuse control |
|---|---|---|---|---|
| Client link code | 12 characters from a 31-letter set (about 60 bits) | Fingerprint only | 7 days, once | 10 wrong codes per tenant per 60 minutes then HTTP 429 (also for a correct code until the window passes) |
| Confirmation link | Random token | SHA-256 only | 1 to 90 days (default 30), one answer | One live link per confirmation; every failure says "This link is no longer open" |
| Auditor invite | 32 random bytes | On the grant | 7 days | Resend creates a new one |

A confirmation link proves only that the sender has it. The firm still judges whether the answer is credible.

## 6. Records that cannot be changed (database triggers)

Append only: every history and event table, `ap_access_log`, `ap_alert_log`, `ap_security_incident_events`, bridged requests, release snapshots, confirmation answers (the firm's review fields move once). Frozen after publication: methodology versions. Locked after the status says so: workpapers (LOCKED), signed letters, issued and superseded reports. Security incident details, dates and the personal-information assessment cannot be altered once set; status only moves forward and closing needs a note. The full list of trigger messages is in 12.

## 7. Logging

| Log | What it records | Limits |
|---|---|---|
| `ap_access_log` | Workpaper opens (server side, one entry per person per workpaper per 10 minutes), engagement zip downloads, stored evidence file opens (mandatory), time report and inspection CSV downloads (reported by the browser) | List views and other record types are not logged. A browser can block its own report. A log entry shows a download happened, not what was done with the file. |
| `ap_*_history` | Each state change with who and when; names are shown beside ids in engagement, misstatement and communication histories | Other histories show no names yet. Name is read as now, not as at the time. |
| `AuditTrailFacade` (business side) | Portal views and request or query actions | Business-side only |
| `ap_alert_log` | Reminder emails sent | |

## 8. Files

Stored evidence files (0645): PDF, PNG, JPEG, Word and Excel only (signature checked, not just extension), 10 MB limit, SHA-256 and version stored, append only, hash re-checked on download. **No malware scan** (the platform's scan hook is in a module this one may not use). Default storage is the database (`FileStorageService`), which is the platform's development default; production storage is a platform decision.

## 9. Personal information

Both modules hold personal information (client contacts, staff, auditors, third-party names, evidence files). The firm is the responsible party for its client data; the business for its own. The **security incident register** (0651) records an incident and the dates the firm chose to notify; it sends nothing and states no legal deadline. Whether a matter must be reported, to whom and when is for the firm and its adviser (see 20).

## 10. Known gaps (see also 22)

No MFA verified for firm staff or portal users; no per-user restriction for `READ_ONLY_INSPECTOR`; no malware scan; the access log covers only the listed actions; no endpoint-level cross-tenant test; no verification here of backups or encryption at rest (a platform matter).
