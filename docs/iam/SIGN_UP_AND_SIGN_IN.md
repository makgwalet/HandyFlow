# Sign-up, sign-in and the first days

Built on 26 December 2026 from the audit, tab 2 (findings M1 in part, M2, H13). Migration V1527.
Decided by the owner on that day: 14 days of grace for two-step sign-in, 14 days before the email check starts for companies that already existed,
placeholder legal text as version 0, and 50 / 250 / 1 000 / 5 000 people in one import file (Starter, Growth, Business, Enterprise).

## Sign-up

`GET /api/v1/onboarding/options` gives the business types, size bands, modules with their prices from the price book, and the legal versions in force.
`POST /api/v1/onboarding/registrations` makes the company, its owner and the trial. It is one transaction.

- The server makes the company code from the name (`SlugRules`). People no longer see or type it, except someone who works for more than one company.
- Business type and size band are stored on the company. The type only suggests modules; nothing is ticked beforehand.
- Up to three modules on trial. The trial length comes from the plan.
- Accepting the terms is stored with version, time and address. News by email and by SMS are two separate boxes, both empty at first.

Four journeys come from the size band (`SizeBand`, `Checklist`): working alone, a small team, a larger team, and more than 250 people.

## Setup checklist

`onboarding_items` holds the steps of a company. Company steps are in `SetupStep`. Each module gives its own first task through
`shared.ModuleFirstTask`, implemented in the module's `*ModuleRecords`; a test fails when a module has none. A step is ticked by itself once its record
exists (`SetupCheck`, `ModuleFirstTask`). Optional steps can be skipped. Needs `ONBOARDING_MANAGE`.

## Legal documents

`legal_documents` is never changed or deleted (a trigger refuses it). Version 0 is a placeholder and says that it is not final.
Publish in the admin portal under **Terms and privacy** (`ADMIN_LEGAL_PUBLISH`). Everyone is then asked to accept the new version; they can keep working meanwhile.

## Verified email

Inviting, sending documents to people outside the company, and paying HandyFlow answer 409 `EMAIL_NOT_VERIFIED` until the address is confirmed.
The list is in `VerifiedEmailPaths`. A test reads every controller: a new address that looks like sending must be listed there or in
`src/test/resources/security/sends-nothing-to-a-customer.txt`. `tenants.email_check_from` holds the start for companies that existed before.
Links in emails start with `app.frontend.url` (`FRONTEND_URL`).

## Importing people

Settings, Team, Import people. CSV template, a check that shows every problem by row, then a start. The worker (`PeopleImportWorker`, lease
`identity-people-import`) invites 25 people every 10 seconds, about 150 a minute. Rows with a problem are left out and can be downloaded.
The plan's row limit is in `usage_limits`, metric `IMPORT_ROWS`; the seats of the plan apply as well.

## Two-step sign-in

Required for whoever holds a right with `permissions.needs_second_factor`: managing access, and paying, approving or posting money. It follows the
right, not the name of the role, so custom roles are covered. A new right of that kind must be marked in its migration.

- `MFA_GRACE_DAYS` (14) counts from the person's first sign-in after this release. Empty means only a reminder.
- After that, the right password leads to setting it up before a session is given, and a session without it cannot be renewed.
- Ten recovery codes, stored as hashes, each works once. Making new ones cancels the old.
- Five wrong codes give a pause of 15 minutes. One code of the app works once.
- Lost phone and codes: another administrator can reset it under Team. The person is told by email.
- The secret is encrypted with the same key as other sensitive fields. Losing that key means everyone has to set it up again.

The tills and the Fuel app send the code as `code` with the same sign-in call after the answer `MFA_REQUIRED`. They cannot set it up; that is done in the browser.

## Not in this part

M1 also asks for one account for one person across companies. Someone in two companies still has two user records, and chooses the company at sign-in.
That is prompt 9 of the audit.
