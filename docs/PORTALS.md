# Portals

People outside the company (clients, suppliers, tenants, owners, employees, candidates, learners, auditors) use a portal. There are two kinds.

## With a login

One person has **one** portal login for all portals (`portal_users`, by email). What they see in each portal is decided by that module's own grants. The list is in two places that a test keeps equal: `PortalDoor.java` and `handyflow-web/src/pages/portal/doors.ts`.

| Step | Web | Server |
|---|---|---|
| Sign in | `PortalSignInPage` | the module's `/portal/auth/login`, through `PortalAccounts.signIn` |
| Take up an invitation | `PortalAcceptInvitePage` | the module's `/portal/auth/register`, through `PortalAccounts.forInvite` |
| Forgotten password | `/portal-login/{door}/forgot-password` | `POST /api/v1/portal/account/{door}/forgot-password` |
| New password from the email | `/portal-login/{door}/reset-password` | `POST /api/v1/portal/account/{door}/reset-password` |
| Change password, signed in | the menu at the name | `POST /api/v1/portal/account/{door}/change-password` |

Accounting and Compliance keep their own reset calls, because those send the email in the practice's name.

Rules
- An invitation for someone who already has a portal login asks for **that** password. It never opens another person's account.
- "Forgot password" gives the same answer for an unknown email. The link works once, for 15 minutes; only its hash is stored.
- A new password ends every sign-in made before it (`portal_users.password_changed_at`, V1541). So does switching the login off. The server checks both on every portal request.
- A 401, or a 403 without an error code, means "not signed in" and leads to the sign-in page and back. A 403 with a code is about one record and signs nobody out.

### To add a portal
1. Add it to `PortalDoor` and to `doors.ts`. Sign-in, invitation and password pages then exist.
2. Use `PortalAccounts` in the module's register and login, with `TenantSession.enter` around the invitation. Permit `/portal/auth/**` in `SecurityConfig` and limit it in `RateLimitFilter`.
3. In the web: `portalClient('key')` for calls (never the staff `apiClient`, which carries the staff token), `PortalRoute` around the pages, `PortalFrame` in them.

## With a private link

Project view, guarded site, insurance broker, insurance client, design approval, interview reply and support pages open with the secret in the address and have no password. They use `LinkFrame`, and `LinkWait` while loading or when the link is dead.
