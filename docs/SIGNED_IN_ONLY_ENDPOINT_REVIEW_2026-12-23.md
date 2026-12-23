# Review of endpoints that any signed-in person can reach (all modules)

Written 23 Dec 2026, after patch 0920. The scan itself changed no code; see "Follow-up (0922)" at the end for what was done afterwards. Method: a script read every `*Controller.java` under `platform/src/main/java`, listed each request mapping, and noted whether it carries a `@PreAuthorize` (on the method or the class) and whether the path is on the public list in `SecurityConfig`. It is a text scan, not a compiled check, so a guard added some other way (a manual check inside the method, for example) would show as unguarded.

## Numbers

- 7,967 request mappings were read across 59 module folders.
- Explicitly "any signed-in person" (`isAuthenticated()`): HR 60 (already reviewed one by one in the HR audit and pinned by `HrEndpointGuardTest`), legal compliance 8, notifications 6, training 6, internal audit 2, identity 2 (UI preferences), usage 1.
- No `@PreAuthorize` at all: 190. Of those, 179 are on the public list in `SecurityConfig` on purpose (portal sign-in and registration, signing links, booking links, webhooks, ingest feeds, the broker private link). The other 11 are below.

## The 11 with no permission check and not on the public list

These fall through to "any signed-in person".

| Endpoint | Reading | Action for you |
|---|---|---|
| `POST /api/v1/admin/auth/impersonate` | Safe. `AdminJwtFilter` covers all of `/api/v1/admin/**` except login and the sign-in code steps, accepts only a SUPERADMIN token in the signed-in state, and rejects tenant tokens. `JwtAuthFilter` skips those paths. | Optional: add `@PreAuthorize("hasRole('SUPERADMIN')")` as a second lock, as the other admin controllers have. |
| `GET /api/v1/identity/me`, `PUT /api/v1/identity/me`, `POST /api/v1/identity/me/password` | Own record, meant for any signed-in person. | None. |
| `GET /api/v1/billing/plans`, `GET /api/v1/billing/modules` | Catalogue, meant for any signed-in person (used by the billing and dashboard screens). | None. |
| `GET /api/v1/dev/otp/{x}` (contracting `OtpDevController`) | Only exists when `handyflow.dev.otp-endpoint.enabled=true`, off by default, and the code also refuses outside the dev and test profiles. | Confirm the property is never set in production. |
| `GET` and `POST /api/v1/audit-practice/public/confirmations/{token}` | **Not reachable by the person it is for.** Written as a no-login link for the other party to answer a confirmation, and the audit changelog (0622) says it was added to `SecurityConfig` and the rate limiter. It is in neither today. Commit 27cc1b8b9 ("Updates on booking agency") removed the line from the public list. Without it, a confirmer with no account gets 401. | Decision A below. |
| `POST /api/v1/debtcollection/webhooks/{token}` | Written as public, signed by HMAC; its own comment says it must be added to the public list and the rate limiter. Neither was done, so a provider call is rejected as not signed in. | Decision B below. |
| `POST /api/v1/events/payments/webhook/{provider}` | Same, and documented as needed. Inert today because only the MANUAL provider exists, so nothing is lost until a real provider is added. | Add with the provider (Decision B). |

## Decisions for you

- **A. Restore the audit-practice confirmation link.** Put `/api/v1/audit-practice/public/confirmations/**` back on the public list and add a rate limit (the changelog says 60 per 10 minutes per client). The link token is the credential and failures all say the same thing, so no extra hole is opened beyond what 0622 designed. Opening a public path is a behaviour change, so I have not done it.
- **B. Debt-collection and event-payment webhooks.** Same change, plus the rate limit, for debt collection now; for events when a real provider is added.
- **C. A guard test.** `PortalAuthPublicPathsTest` already pins that every portal sign-in path is public and rate limited, because that mistake had happened three times. A similar test could pin the other public controllers (any controller whose own comment says "public" or "no login") so a later edit cannot drop one silently. This is what would have caught commit 27cc1b8b9.

## Not reviewed in depth

- ~~The explicit signed-in-only endpoints outside HR.~~ Done in the second pass (0923) below.
- Endpoints guarded by a permission that is too wide (for example a read permission on a write) are out of scope of this scan.
- Nothing here was run: no Maven, no security test, no request against a server.

## Follow-up (0922)

You chose to restore the public paths and add a guard test.

- `SecurityConfig` again lists `/api/v1/audit-practice/public/confirmations/**` and now lists `/api/v1/debtcollection/webhooks/**` as public.
- `RateLimitFilter` limits the confirmation link to 60 per 10 minutes per client (the figure the 0622 changelog gave) and the debt collection webhook to 600 per 10 minutes per client. The webhook figure is mine, chosen generous because a provider sends from few addresses and the signature is the real gate; change it if your providers send more.
- The events payment webhook is still not public, on purpose: only the MANUAL provider exists. `PublicPathsPinnedTest` records it as deferred and fails once the path is added to `SecurityConfig`, as a reminder to take it off the deferred list.
- New `PublicPathsPinnedTest` pins five public paths (the two restored ones, the recruitment agency interview reply, and online booking and booking manage) in `SecurityConfig` and `RateLimitFilter`, and checks that every controller whose own comment asks for a public entry has one.
- Not done: the optional `@PreAuthorize("hasRole('SUPERADMIN')")` on `impersonate`, and the in-depth review of the signed-in-only endpoints outside HR.
- Not run: Maven, the Spring security chain, a real request. The new test was run in the workspace harness only.

## Second pass (0923): the signed-in-only endpoints outside HR

I read each controller method and the service method behind it, to see whether it limits the answer to the caller's own records. Report only, no code changed. This is a reading of the source, not a test run.

| Area | Endpoints | Result |
|---|---|---|
| Legal compliance, attestations | `GET /mine`, `POST /{id}/respond` | Own only. `mine` asks for the caller's rows; `respond` returns "not found" for someone else's, so a stranger cannot tell it exists. |
| Legal compliance, written resolutions | `GET /mine`, `POST /{id}/respond` | Own only, same pattern. Closed or past-deadline answers are refused. |
| Legal compliance, declaration returns | answer, declare | Own only (`own()` rejects a return that is not the caller's, as "not found"). |
| Legal compliance, incidents | `POST` report | Open to any signed-in person on purpose: anyone can report. The reporter is recorded and sees what they filed. |
| Training | `GET`, `GET /sessions`, `POST /bookings`, `DELETE /bookings/{id}`, certificate PDF | Own only, through the caller's linked employee. Someone else's booking or certificate looks the same as none. A login not linked to an employee is refused. The open-sessions list shows the company's open sessions to any employee, which is the point of it. |
| Training, team | `GET` team | Only the caller's direct reports (empty if they have none). |
| Internal audit reports | list, read, raise a comment | Managers see all (narrowed by engagement scoping when on); anyone else sees only reports they are named on, only where the kind may see that stage. Raising a comment needs the manager or a named reviewer. Reading an issued report as a named recipient is counted and put on the audit trail. |
| Notifications | list, unread count, mark read, mark all, preferences | Own only. Marking one read looks it up by the caller, so someone else's id is "not found". |
| UI preferences | `GET`, `PUT /me` | Own only; the tenant defaults need a separate right. |
| Usage | `GET` | **Company-wide, not own.** Any signed-in person sees this month's invoice count and seats against the plan limits. Low sensitivity, and the endpoint says limits are provisional, but it is not limited to roles that run billing. Your call whether that matters. |

### Two things to look at

1. **Usage snapshot visible to every signed-in person.** Done in patch 0928 (owner's choice): `GET /api/v1/usage` now needs BILLING_READ, BILLING_MANAGE or USER_INVITE (USER_INVITE keeps the seat meter on the Team screen for whoever invites people). The meter no longer asks the server for anyone without one of these.
2. **Possible mismatch on audit report comments (not confirmed).** `AuditReportController.get` skips the engagement-assignment check for non-managers so that named recipients can read without being on the engagement, but `raise` runs `access.requireFor(REPORT, id)` for everyone. If engagement scoping is on and a named reviewer is not assigned to the engagement, they may be refused when raising a comment. That would be a usability gap, not a leak. I did not run it and did not check how reviewers are normally assigned.

No endpoint in this pass returned another person's records.

**Update (patch 0929):** `AdminAuthController.impersonate` now also has `@PreAuthorize("hasRole('SUPERADMIN')")`, so it no longer relies only on `AdminJwtFilter`. Pinned by `AdminImpersonateGuardTest`.

**Update (patch 0931):** the audit report comment mismatch was confirmed in the code: with engagement scoping on, a named reviewer who is not assigned to the engagement could read a report but `raise` refused them. `raise` now runs the engagement check only for managers, the same as `get`; the service still limits a comment to a named reviewer or a manager, and only while the report is in factual review. Pinned by `AuditReportCommentAccessTest`.
