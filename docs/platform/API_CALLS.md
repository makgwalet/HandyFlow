# Every web call has an address on the server

## The check

`npm run check:api` in `handyflow-web`, and in CI (job *Web types and build*). It needs Node and a JDK 21, takes about 25 seconds, and needs no Maven, database or running server.

1. `tools/api/ApiDescription.java` reads the controllers with the Java compiler's own parser and writes an OpenAPI description: addresses, verbs, parameters, and the fields of what goes in and out.
2. `scripts/api-calls.mjs` finds every call in the web, the admin app, the guard app and the fuel app. It follows constants, small functions, helpers and component properties, also from other files.
3. `scripts/check-api-calls.mjs` compares them. A call without an address, or with the wrong verb, fails the build and is named with its file and line.
4. `scripts/api-types.mjs --check` fails when the types for tests are not up to date. Make them again with `npm run api:types`.

`ApiDescriptionMatchesTheServerTest` starts the application and compares its real addresses with the description, so a mistake in step 1 shows.

### The reviewed list

`scripts/api-calls.reviewed.json` holds calls whose address is only known at run time, each with the reason. An entry can have a last day (`until`); after it the build fails again. An entry that is not needed any more also fails. Add one only when the address cannot be written so that the check can follow it.

### What it does not see

Fields that are sent or read under a wrong name, and an address that the server sends itself. The first is what the types are for.

## Made-up answers in tests

`src/test/serverReplies.ts`: `fakeServer<Replies>()`. An address that the server does not have, or an answer with a missing or wrong field, does not compile. A call without an answer fails with its address. Types exist for Fuel and Marketing; add a part in `PARTS` of `scripts/api-types.mjs`.

Moved so far: `FuelDashboard.test.tsx`. About 740 test files still make up answers without types. The check above covers their addresses; their fields are not covered until they are moved. Do it module by module, when a module is changed.

## Found on 2026-12-31

| Call | Found | Done |
|---|---|---|
| Fuel: `dashboard`, `dashboard/margin`, `dashboard/cost-to-serve` | Written over on 17 November | Waits: `docs/fuel/FUEL_FIGURES_DEFINITIONS.md` |
| Marketing: `approvals/pending` | Never on the server. No trace in Git, docs, patches or the owner's folder | Waits, see below |
| Marketing: `journeys/{id}/conversions` | The same | Waits, see below |
| Clinic: sick note from the patient's overview | Asked with GET, the server has POST. **It never worked**, and the test replaced our own helper | Repaired |
| Security: cameras | First called an address that does not exist, then the right one | Repaired |
| Payroll Bureau: firm logo | `{module}` in the address, not used by any screen | Removed |

The five that wait are on the reviewed list until **31 January 2027**.

## Marketing, for the owner to approve

**`GET /marketing/approvals/pending`** (`MARKETING_READ`): campaigns in review, the oldest first, with name, version, when it was submitted, and whether this person may approve. That is `MARKETING_ADMIN`, and not the person who submitted it unless the company allows that. The same rule as the Approve button. Recommended: build it. It is small, and without it an approver only hears by email.

**`GET /marketing/journeys/{id}/conversions`** (`MARKETING_READ`): the screen already says what it means, so this only writes it down.

| Figure | Definition |
|---|---|
| Enrolled | Different contacts who were ever in the journey |
| Emailed | Of those, who got at least one of its emails |
| Paid | Of those, who paid after joining and at most N days after their last journey email. N is the attribution window in Marketing settings |
| % | Paid / emailed |
| Revenue, net | Those payments in rand; net is less their refunds. Other currencies are counted, not added |
| Days to pay | From joining to the first payment, on average |

It looks at who was in the journey. Campaign revenue looks at the last click. So one payment can be in both, and the two must not be added up; the screen should say so. Recommended: build it.
