# Moving the Guard app to the platform sign-in

Plan of 27 December 2026. **Nothing here is built, and the Guard app was not changed.** It keeps its own sign-in (`/auth/guard/login`), tokens (`security_guard_tokens`), phones
(`security_devices`) and addresses (`/guard/**`). `GuardJwtFilter` and `JwtAuthFilter` do not look at each other's addresses, and a guard token opens nothing on the worker side.

## What is different today

| | Guard | Platform |
|---|---|---|
| Person | `security_guards`, optional link to HR | membership, employee in HR required |
| Identity in the records | `guard_id` in shifts, scans, incidents, equipment | `users.id` |
| Phone | an install ID that the phone states | a key that the phone proves |
| Token | 13 hours, no renewal | 15 minutes, renewed with the key |
| PIN lock | 30 minutes | 15 minutes |
| Without signal | the token's 13 hours | up to 72 hours |
| Saved work | one address per kind, `clientRef` | one address, a result per item |
| Company suspended | panic, clock-out and uploads still work | 402, the phone keeps it |

## What must not get worse

1. **Panic.** It never waits for a renewal, a batch or a plan check. It keeps its own address and also works for a suspended company.
2. A guard on shift is not signed out by the move.
3. Shifts, scans and incidents keep `guard_id`. Evidence is not rewritten.
4. Armoury and equipment stay with signal only.
5. The clock-in rules stay: the server decides who, whether the PIN was right, and where.

## Steps

Each step can be released alone and undone alone.

| | Step | Ready when |
|---|---|---|
| 1 | **Link.** Report guards without an HR link. Add `security_guards.membership_id` (empty). Decide about guards of subcontractors, who are not employees | the company sees who is missing |
| 2 | **Memberships.** For linked guards make the worker membership and `workers` line, and copy the PIN hash (both are bcrypt), so nobody gets a new PIN. The employee code becomes the staff number | same PIN works in a test company |
| 3 | **App description.** `GuardApp` (`security-guard`) with the addresses under `/guard/**`. `GuardJwtFilter` accepts both kinds of token and turns a worker token into the same guard, through `membership_id` | the audience test lists every guard address; old tokens still work |
| 4 | **Panic.** Its address takes a worker token whose 15 minutes are over, if the phone's key signed the request and the phone is not blocked | panic works after 13 hours without signal |
| 5 | **Saved work.** `GuardSync` for scans, incidents, gate log and post orders. The item ID is the old `clientRef`, so work sent by the old app is not done twice | duplicate test with old and new app |
| 6 | **App.** Register the phone with a code, then sign in. The old sign-in stays in the app for one release, chosen per company | pilot at one site for two weeks |
| 7 | **End of the old way.** Stop issuing old tokens, wait 13 hours, close `/auth/guard/login`. Keep the tables for the history | no old token used for 30 days |

Billing: from step 2 a guard counts in `worker_activity_days` when they sign in the new way. Until step 7 the monthly reading by staff stays, and a guard must not be counted twice in it.

## Decisions for you before step 1

1. Do subcontractor guards become employees in HR, or does the platform get workers without an HR record?
2. PIN lock: 15 minutes as on the platform, or 30 as guards have now?
3. How long may a guard phone work without contact? 72 hours is long for a post that should report every round.
4. Which site is the pilot?
