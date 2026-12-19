# Verification checklist for patches 0654 to 0852

What has been checked here and what has **not**. Most of the server Java from patch 0717 onward has never been compiled or run: the workspace that wrote it has no Spring, Lombok, JUnit or Mockito jars. It was syntax-checked and its pure rules were run in a stand-in harness. Passing the steps below is what turns "written" into "verified". Nothing here says the system is ready for production; that is your call after the steps, and after the device runs.

Commands are suggestions from the repo layout. Adjust them to your setup (PowerShell, from the repo root `D:\Projects\HandyFlow`).

## 1. Apply the patches

1. `git am -3 <patch>` for 0654 through 0812 **in numeric order**. Apply **0763 before the first Maven run** (it is a fix the later server code relies on).
2. If a patch stops with a conflict, do not skip it: tell me which one and paste the output.

## 2. Compile and run the server tests (the step that matters most)

From `platform/`:

1. `.\mvnw.cmd -q -DskipTests compile` first. Compile errors are the most likely finding; each is quick to fix. Paste the first few.
2. Then the tests, by module (Docker must be running if the tests use Testcontainers):
   - `.\mvnw.cmd test -Dtest="za.co.handyflow.platform.pos.**"`
   - `.\mvnw.cmd test -Dtest="za.co.handyflow.platform.supplychain.**"`
   - `.\mvnw.cmd test -Dtest="za.co.handyflow.platform.security.**"`
   - `.\mvnw.cmd test -Dtest="za.co.handyflow.platform.agriculture.**"`
   - `.\mvnw.cmd test -Dtest="za.co.handyflow.platform.tasks.**"`
   - `.\mvnw.cmd test -Dtest="ArchitectureVerificationTest,AuthorityCatalogueCoverageTest"`
3. Then the whole suite once: `.\mvnw.cmd test`. Anything that fails and is outside POS, Supply Chain, Security and Agriculture is probably older; say so and I will not touch it.

Tests written without being run (most likely to need small fixes): the Mockito and Spring controller and service tests, for example `AgFarmAccessControllerTest` and the three Agriculture summary service tests. The source-reading wiring tests and the pure rule tests were run here and passed.

## 3. Start the server so the database changes apply

Start the app against a scratch copy of the database first. Flyway applies the new migrations in order: **V1317 to V1388** (POS cards, Security split V1361, Agriculture split V1362, farm access V1363, Tasks permission V1364, Tasks history table V1365, Tasks board visibility V1366, Tasks followers V1367, Tasks settings V1368, Tasks checklist owner V1369, Tasks saved views V1370, Tasks repeating V1371, and the ones between). Watch for any migration error and paste it. The migrations were run here on a scratch Postgres 16, but not on a copy of your data.

## 4. Settings you must set

- `handyflow.pos.card-code-secret` in your **secrets store** (never in the repository; there is no default). Needed before gift cards are turned on. Cards are off until an owner turns them on, and that needs the lock numbers (how many wrong codes, and for how long).
- Nothing else is required: every new behaviour is off or unchanged until switched on, except the items in section 6.

## 5. Role changes to make after the migrations (data, not code)

- **Security:** take `SECURITY_ARMOURY_ADMIN` away from roles that hold `SECURITY_MANAGE` but not `SECURITY_ADMIN` (V1361 gave it to every `SECURITY_MANAGE` role so nothing broke on day one). Then give the other new Security permissions only to the roles that should have them.
- **Agriculture:** V1362 gave the new narrower change permissions to roles that had them before; remove the ones a role should not have. Create the **Field worker** role from its template (Agriculture access screen, role templates): `AGRICULTURE_READ` plus `AGRICULTURE_CAPTURE`.
- **Agriculture farm access:** nobody is limited to certain farms until an owner sets a list on the farm's Access tab.

- **Tasks:** V1364 gave the new `TASKS_CONTRIBUTE` to every role that holds `TASKS_MANAGE`. Give it (with `TASKS_READ`) to roles that should comment, tick checklist items, complete their own tasks and log their own time without editing tasks. Nothing is taken away.

## 6. Behaviour that changed on purpose (tell your people)

- **Security attendance override** (0810): dismiss a no-show, force-close overtime and force-close a device session now need a written reason of at least 10 characters. A script that overrides with "ok" gets a 400.
- **Agriculture, only for people limited to certain farms:** other farms answer "not found"; a farm transfer to a farm outside their list is refused; reminders about other farms are not sent to them. Unrestricted people see no change.
- **Tasks** (0817-0833): the timesheet CSV puts an apostrophe in front of text starting with `=`, `+`, `-` or `@`; the assignee picker lists active users only; a task's linked record must exist in the company (400 `INVALID_LINK`); a comment now also notifies the person who created the task; time entries can be edited or deleted by their author or a manager, and every change appears in the new History tab. **Repeating tasks** (0833): a task set to repeat makes one next copy when finished (due on the next date after today). Existing tasks do not repeat. **Saved views** (0832): people can save board filters under a name, private to them. **Bulk change** (0831, no migration): managers can select cards and change up to 100 tasks at once; each follows the normal single-task rules. **Checklist owners** (0830): checklist items can be given a person and a date; the person can tick their own item; no full subtasks. **Tags** (0829, no migration): tasks can carry up to 10 short tags, shown on cards and filterable. **Daily digest** (0828): off until an administrator ticks it on the boards screen; then people get one 08:00 summary and the per-task due-soon and overdue alerts stop for that company. **Followers and @mentions** (0827): people can follow a task and mention others in comments; they are told about comments, never someone outside a members-only board. **Members-only boards** (0824-0825): nothing changes until an administrator sets a board to members-only; then non-members cannot see the board or its tasks anywhere (lists, counts, task links), administrators still can and it is logged.
- **HandyFarm app:** treatments and scouting notes can be entered with no signal. A treatment kept on the phone does not show a withdrawal period on the farm until it is sent (the app says so).
- **Guard app:** gate arrivals queued by an older version have their ID number moved from the database into the phone's keystore the first time the new version opens.

## 7. Web front end

From `handyflow-web/`: `npx vitest run --environment jsdom` (the whole suite takes a while; the Security and Agriculture folders passed here), and `npx tsc -p tsconfig.app.json --noEmit` (takes over two minutes). Known errors that were already there and are not from these patches: `securityPdf.test.ts`, `ExternalAuditPage.test.tsx`, a few unused-import errors in `pages/internal-audit` and `pages/settings`. Then open the Security and Agriculture screens in a browser with one full-access user and one limited user. Nobody has looked at these screens in a browser yet.

## 8. The apps

- **POS desktop (`HandyFlow-Apps/handyflow-pos-desktop`):** `npm test`, `npm run build`, then `npm run tauri-dev` on a Windows till with a real printer and drawer. The Tauri shell, printer, drawer and offline replay were never run here. Follow `docs/pos/POS_ACCEPTANCE_RUNBOOK.md`.
- **HandyFarm (`HandyFlow-Apps/handyfarm-offline-increment/handyfarm`, Expo 52):** `npx jest`, `npx tsc --noEmit` (both passed here), then a real phone: enter a weight, a treatment and a scouting note in airplane mode, turn the signal back on, and confirm they arrive once. Refuse one on purpose (for example a treatment on a sold animal) and confirm it appears on the **Not sent** screen.
- **Guard app (`HandyFlow-Apps/handyflow-guard`):** `npx jest` and `npx tsc --noEmit` passed here. The device pilot (`docs/security/GUARD-APP-PILOT-TEST-SCRIPT-2026-11-12.md`, steps A to J) needs real phones. First thing to check: a gate arrival queued by an old version loses its ID number from the database on first open (0809; the SQL that finds the old rows is not covered by any test).

## 9. Still open (waiting on you)

- POS questions: Q4, Q17, promotions, Q22, Q24 (owner numbers needed), Q21, Q23, Q25, Q8, and the `created_at` timezone query: `SELECT created_at, now() FROM pos_transactions ORDER BY created_at DESC LIMIT 3;`.
- Security API keys and webhooks: `docs/security/SECURITY-API-KEYS-AND-WEBHOOKS-PROPOSAL-2026-12-17.md`.
- HandyFarm: the rest of the questions in `docs/agriculture/AGRICULTURE-HANDYFARM-OFFLINE-FLOWS-PROPOSAL-2026-12-17.md` (mortality, input applied and harvest offline wait for a field pilot).
- Agriculture: whether a sire or dam may come from another farm (allowed today); whether farm access should reach inside a farm to production units.

## 10. Noted, not touched

- `HandyFlow-Apps/clinic-desktop` has `node_modules` and a `.env` committed in git. Remove them from the repository and rotate anything the `.env` held.
- No legal, tax, standards or card-payment compliance claim is made anywhere in these patches. Gift-card codes are never stored in clear, and full card numbers and PINs are never captured.
