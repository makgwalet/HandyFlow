# Field workers

Built on 27 December 2026 (V1532). A driver is not a smaller office user: a worker reaches one app, on a phone that a supervisor registered, with a PIN.

## Who a worker is

- A **membership** (`users`, `member_type = 'WORKER'`) with a line in `workers`, which belongs to an employee in HR. It has no email address and no password, so it cannot open the web.
- Somebody who **signs in on the web already** keeps that membership and gets the PIN beside it. One person stays one record. They hold a seat and are not counted as a worker.
- The app gives one role, made per company (`system_key = 'APP:<app>'`). A token carries what the person has **and** the app may carry, whatever else they may do on the web.
- No `accounts` line is made. An account belongs to an address or number that its owner has proved (V1528), and nobody proves a phone number yet. The phone number is kept on the
  worker for that later step.
- The end is the end of the membership: `POST /people/{id}/end`, an end date, or the end of employment in HR. Coming back makes a new membership.

## Phones

1. A supervisor makes a code: 8 characters, 15 minutes, once. For one worker, or for a **shared phone** with a name.
2. The phone makes an Ed25519 key, keeps the private half in its keystore and sends the public half with the code (`POST /devices/activate`).
3. Signing in and renewing are **signed** with that key, with a time that must be higher than the last. So a staff number and PIN are worth nothing on another phone, and a stolen
   renewal token is worth nothing without the key.

A new phone for one worker blocks their old one. **Lost or stolen** ends every session on the phone within 15 seconds on every server; the app deletes everything on it, also work that
was not sent, when it next has signal.

| Rule | Value |
|---|---|
| PIN | 6 digits, no easy ones; 5 wrong tries lock it for 15 minutes; the first PIN has to be changed |
| Access token | 15 minutes, `aud = app:<app>` |
| Renewal | 30 days, renewed on use |
| Without contact | 72 hours at most, the company can shorten it (Settings, Team, Field workers) |

**Shared phone:** each person signs in with their own PIN. The session of the one before then only sends what they had saved, under their own name.

## Which token opens which address

`shared.WorkerApps` decides, and `JwtAuthFilter` asks it at every request:

- A token of an app opens `/sync/{its app}`, `/worker/**` and the addresses that the app lists. **Everything else is refused**, public pages too (`403 WRONG_AUDIENCE`). A new endpoint is
  closed to workers without anybody thinking of it.
- A token of the web opens everything except `/sync/**` and `/worker/**`.
- `WorkerAudienceCoverageTest` walks every controller and compares with a written list. Opening an endpoint to an app means changing that list.
- Fuel's driver addresses still take a web token as well, because drivers without a PIN sign in with email for now.

## Sending work: `POST /sync/{app}/batches`

1 to 100 items, `{id, type, payload, capturedAt, offset}`, in the order in which they were done; photos one at a time to `/sync/{app}/files`. 200 has a result for each item. Any other
status means that nothing was looked at.

| State | Meaning | The phone |
|---|---|---|
| SYNCED | It is in the application | deletes it |
| REJECTED | It can never be | shows why; a second try is a new item |
| CONFLICT | The records have moved on, it is older than the limit, or the clock was ahead. Nothing was overwritten | shows "with your supervisor", asks again |
| PENDING_SYNC | Not now | keeps it |

- The ID comes from the phone. The same ID gives the first answer again; the same ID with other content is refused (`ID_USED`).
- `sync_items` keeps who, which phone, the time and offset of the phone, the time of arrival and the outcome. The content is kept only while somebody still has to decide.
- **Never offline:** payments, approvals, permission changes and ledger postings. A handler with such a type stops the server from starting (`WorkerRules.neverOffline`).
- The supervisor decides in Settings, Team, Field workers: save it now in the name of the worker, or close it with a note. Nobody settles their own work.
- After the last day, work from before it can still arrive for **seven days**. It is saved and marked for somebody to look at. Work from after the last day is refused.
- A company that is read-only gets 402 and the phones keep everything.

## Billing

`worker_activity_days` has one line for each person, app and day, in South African days. Signing in with the PIN counts, and work counts on the day it was done. A phone that only renews
itself does not. The monthly invoice counts different people without a web sign-in. A reading entered by HandyFlow staff goes first, which is still needed for Guard. No price is charged
until the owner has approved it.

## Adding an app

1. A bean `WorkerApp` in the module: key, rights, the existing addresses it needs (`FuelDriverApp`).
2. A bean `SyncHandler` that hands each type to the services the web uses (`FuelDriverSync`).
3. The new addresses in `WorkerAudienceCoverageTest`.

## Not built

A QR code for the activation code (it is typed), proving a phone number, a list of the days for the customer, and cleaning up old `sync_items`.
