# Insurance Brokerage: configuration, switches and scheduled jobs

Everything is **off, empty or behaviour-preserving until an admin chooses otherwise**, except the one default noted. There are no server environment variables specific to the brokerage module.

## 1. Company settings

| Setting | Where | Right | Default | Effect |
| --- | --- | --- | --- | --- |
| VAT rate on commission | Commission > settings card | ADMIN | **0** | New invoices take VAT from it; old ones never change. Treatment is the tax adviser's |
| Client invoice on activation | same | ADMIN | **on** | Off: activating or renewing raises no client invoice (expected commission is still recorded) |
| Limit advisers to the clients they look after | same | ADMIN | off | Adviser access (V1379) |
| Credit on cancel | same | ADMIN | off | Cancel credits the open balance of sent/part-paid invoices (V1478) |
| Branch access | Clients > Branches | ADMIN | off | Branch limit (V1391) |
| Renewal look-ahead | Renewals > "How far ahead" | ADMIN | 90 days (14 to 365) | |
| Representative end-date window and yearly hours figure | Representatives | ADMIN | 60 days (14 to 365); no hours figure | The figure is a note only, never a target |

`GET /settings` returns all of these to anyone with a brokerage role; `PUT /settings` needs ADMIN and records before and after in the history.

## 2. Company-named lists (nothing pre-filled)

| List | Where | Notes |
| --- | --- | --- |
| Client stages, segments, branches | Clients > Stages and segments | Retiring a name stops offering it; clients keep it |
| Lead stages | same ("Lead stage") | |
| Onboarding items per client type | Clients > Onboarding checklist | Retired items stay on clients already started |
| Fee types | Client fees | Company's own names; no prices supplied |
| Insurer products | Insurers / Quotes | Name, cover type, note |

## 3. Reference lists fixed in code

`InsBrokRules.LINES` (MOTOR, PROPERTY, HOME, EQUIPMENT, COMMERCIAL_ASSET, LIABILITY, OTHER), `FREQUENCIES` (MONTHLY, QUARTERLY, ANNUAL), `CLIENT_TYPES` (INDIVIDUAL, COMMERCIAL), `RENEWAL_OUTCOMES`, `ENDORSEMENT_TYPES`, document types, quote steps. The owner chose "all lines, configurable" in the first round; for now the list is code-defined. Changing it is a code change.

## 4. Numbers and limits (all in `InsBrokRules` unless noted)

| Limit | Value |
| --- | --- |
| Renewal chain walk | 50 terms |
| Statement upload | 500 lines at a time |
| Expiry reminders | at 30, 14 and 7 days |
| Repeat payment guard | same amount, same invoice, 2 minutes |
| Renewal grace (expired and unrecorded) | 60 days |
| Income range | at most 3,660 days |
| Splits | 2 to 5 advisers; whole percents totalling 100 |
| Quote amount | at most 1,000,000,000 |
| Client link life | 7, 30 or 90 days |
| Document size | 15 MB |
| Credit note reason | at least 5 characters |
| Adviser statement month | 2000 to 2100 |

## 5. Scheduled job

| Time (SAST) | Job | What it does | Who |
| --- | --- | --- | --- |
| 10:30 daily | `InsBrokNotificationScheduler` | (1) **Expiry reminders**: a policy gets at most three reminders, when it first comes within 30, 14 and 7 days of its end (a policy first noticed late gets one for the stage it is in; changing the end date starts reminders again); the message names the client (name only) and the days left. (2) **Marks EXPIRED** the day after the end date when no renewal exists, and sends the same people an expired notice | Company administrators plus the client's adviser if active |

It is the only scheduled job and uses the platform notification service. The job's own class comment still calls its shape a placeholder; the cron value `0 30 10 * * *` (Africa/Johannesburg) is real.

## 6. Migrations

V1372 to V1394, V1471, V1473 to V1478 (listed with their patches in `INSURANCEBROKERAGE_CHANGELOG.md`); the first tables are in V268. Every migration is safe to run twice. Permissions were seeded in V268, V269 and V1391 (V590 adds their descriptions).
