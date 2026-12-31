# A new phone for a guard (V1558)

1. The supervisor opens the guard, Devices, **Replace device**, and gives the guard the six-digit code. It works for 15 minutes. Asking again makes the earlier code stop.
2. On the new phone the guard opens **New phone?** on the sign-in screen, and enters the code and their own phone number or employee code.
3. The old phone is closed, every session ends, and the guard signs in with their PIN. The supervisor who issued the code gets a message.

| | |
|---|---|
| Wrong code, wrong guard, unknown guard, used, expired or locked code | One and the same answer (`ACTIVATION_REFUSED`), so it tells a stranger nothing |
| Five wrong tries for a guard | The code is dead, also for the guard. The supervisor is told and can issue a new one. The guard's current phone keeps working |
| Tries under another name | Do not count against the guard who has the code |
| The phone belongs to another guard, is shared, or was withdrawn | Refused with the reason, as at enrolment. The code can still be used on another phone |
| Tries from one address | Five in 15 minutes, as before |

A failure is counted in a transaction of its own, because the refusal rolls back everything else.

## Old app versions

No version of the guard app had a screen for this: the function was there, and nothing called it. So the new field is needed from the start. If there is an app in use that does send the code alone, set `GUARD_ACTIVATION_OLD_APP_UNTIL=2027-01-31` before the server goes live: until and including that day it is let in. In that time a stranger can still use a code alone, so keep it short.

## Release and undo

Server first, then the app. Undo: go back to the code before V1558, then run the two lines at the top of the migration.
