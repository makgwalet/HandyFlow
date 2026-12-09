# External Auditor — changelog

## Patch 0573: an auditor with an existing account can accept a further invite (finding F1)

**What changed**
- New `POST /api/v1/auditor/portal/auth/accept-invite` (signed-in portal user, body `{inviteToken}`). It attaches the invite's access to the signed-in account when the invite was sent to that account's email (compared ignoring capitals and spaces). Refused when the invite is invalid, expired or used, the account is disabled, or the emails differ.
- The accept-invite screen: if registration answers that the account already exists, the screen switches to "sign in and accept"; there is also an "I already have an auditor account" link. Sign-in then accept, then on to the portal.
- Rate limit for the new endpoint: 10 per hour per caller, like the other portal auth endpoints.
- `AuditorPortal.test.tsx` was missing its jsdom marker, so its 6 tests failed with "document is not defined" before this patch; the marker is added and they pass.

**Known limits**
- The email check relies on the email stored on the invite. An auditor invited at one address and signed in as another must be re-invited at the right one.
- A portal account made through another portal (for example an accountant) with the same email can now accept an auditor invite too. That is intended, since the account is shared, but the shared account table is still one list across portals (finding F6).
- No change to registration itself, or to what an auditor sees once access is added.

**Checked**
- `AuditorInviteRulesTest`: 4 pass. Syntax check of the changed Java.
- vitest for the auditor portal: 9 pass (3 new, 6 existing now running); `tsc` reports nothing for auditor files.

**Not run**
- Maven compile, Spring start, the endpoint. Whether the portal token filter authenticates requests on this path (it is under the open `/auth/**` pattern, but the method requires `PORTAL_USER`) was reasoned from the security config, not run; if the endpoint answers 401 for a signed-in auditor, that is the first thing to look at.
- No browser check.
