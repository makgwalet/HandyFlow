# Admin portal sign-in

Closes audit findings C1, C2, H7 and H8 (26 Dec 2026). Migration V1519.

## Before you deploy

1. Set `ADMIN_JWT_SECRET` (`openssl rand -base64 32`). It is required and must differ from `JWT_SECRET`; the server does not start otherwise.
2. If the database has no other active admin, set `ADMIN_BOOTSTRAP_EMAIL`, `ADMIN_BOOTSTRAP_PASSWORD` (12 characters or more) and, if you like, `ADMIN_BOOTSTRAP_NAME`. V1519 disables `superadmin@handyflow.co.za` while it still has the hash published in V42, so use a different address.
3. Deploy the server and `handyflow-admin` together. Everyone signed in to the portal must sign in again.
4. Sign in, set up two-factor, choose a new password, then delete `ADMIN_BOOTSTRAP_PASSWORD`. The variables are ignored while any active admin exists.

## Steps

| Call | Needs | Gives |
|---|---|---|
| `POST /auth/login` | e-mail and password | always a 5-minute PARTIAL token; state `TOTP_REQUIRED` or `TOTP_SETUP_REQUIRED` |
| `POST /auth/totp/setup` | PARTIAL token as Bearer | secret; 409 when two-factor is already on |
| `POST /auth/totp/confirm` | PARTIAL token as Bearer, code | the same answers as `verify-totp` |
| `POST /auth/verify-totp` | `partialToken` and code in the body | `AUTHENTICATED`, or `PASSWORD_CHANGE_REQUIRED` |
| `POST /auth/password` | that step's token as Bearer | `AUTHENTICATED` |

All paths are under `/api/v1/admin`. The admin is always the one in the token. Step tokens are encrypted, so they do not show the admin id.

## Rules

- Five wrong passwords or codes, counted together, lock the account for 15 minutes. Only a right code clears the count. Each address also gets 10 tries per route per 10 minutes.
- `POST /admin-staff/{id}/totp/reset` with a reason: a different SUPERADMIN only; written to the audit log. The next sign-in sets two-factor up again.
- **Enrolment window:** while an account has no two-factor (new, or just reset), whoever has its password can enrol their own phone. Reset only when the person is ready to sign in, and by phone, not e-mail.

## Who may do what

The authorities and their metadata are in `AdminAuthority`; the roles are in `AdminRole`. They are not in the company `permissions` table on purpose, so no company role can hold one.

| Role | May |
|---|---|
| SUPERADMIN | everything |
| SUPPORT | read companies, catalogue and staff list; read-only company view; support inbox |
| FINANCE | read companies, billing and catalogue; invoices and discounts |
| READ_ONLY | read companies, billing, catalogue, audit log and system status |
