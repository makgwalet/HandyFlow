# Clinic changelog

Newest first. The plan this follows is `10-CLINIC-MODULE-PLAN` (P0 list). Clinic stays parked for new features until the owner unparks it; these are fixes.

## 0998 — Filling in a letter template for a patient or visit is now access-logged (server only, no migration)

**What changed**
- Opening a letter template filled in for a patient (`patientId`) or a visit (`consultationId`) is now recorded in the access log as a read of that patient file or consultation. If both are given, both are recorded. This closes the gap named in 0996.
- A template opened with neither id holds no patient data and is not logged.
- The access log stores the path only. The query (names, ids, recipient) is used to find whose record was opened and is never stored.

**What this does not do**
- Still not logged, because they hold no patient data: letterhead logos, question groups, visit-type groups and stages, practitioner time-off and working hours.
- Only the Spring wiring is new and was not compiled or run here. `ClinicAccessLogRenderTest` runs the id-finding on its own (7 tests); the wiring is checked from source text by `ClinicIsolationRulesTest`.

## 0997 — A failed clinic money posting shows in Accounting's posting problems (server only, no migration)

**What changed**
- A write-off or scheme payment that cannot reach the ledger is now also listed in Accounting > posting problems, not only on the clinic's own "money waiting" list. Two cases:
  - a missing account (for example Accounts Receivable or Bad Debts is not in the chart of accounts) is queued with a plain reason before the error is raised;
  - a posting that fails for any other reason (the journal build or save) is queued with its journal, so Accounting can retry it there. When it later posts, the problem closes itself.
- A scheme payment that is still waiting for someone to choose a bank account is **not** queued: it is waiting, not failing. It stays on the clinic's waiting list.
- The queue line reads "Clinic: Claim write-off on claim <id>" (or scheme payment). No patient name or reference is put there.
- One key per clinic posting record (`clinic:money-posting:<id>`), the same one the journal already used, so a retry cannot post twice.
- The clinic's own FAILED status and "money waiting" screen are unchanged.

**What this does not do**
- A retry from Accounting's queue posts the journal but does not mark the clinic's own row as posted. The clinic row catches up the next time "Post waiting" is run, which finds the existing journal and does not post again.
- Only the Spring wiring is new; it was not compiled or run here. The new test `ClinicMoneyQueueRulesTest` checks the rules and the wiring in the source text.

## 0996 — Tenant-isolation and access-log tests; reads of appointments, prescriptions and claims are now logged (server, small web label change, no migration)

**What changed**
- The access log now also records a successful read of one appointment (`/appointments/{id}...`), one prescription (`/prescriptions/{id}...`) or one medical-aid claim (`/billing/claims/{id}...`, including its PDFs and ledger). They show in Clinic > Access log as "Appointment", "Prescription" and "Medical-aid claim". A read under a patient path is still recorded as the patient.
- New test `ClinicIsolationRulesTest` reads the Clinic source and fails the build when:
  1. a repository `@Query` does not filter on the practice (short allow-list with a reason for each: shared catalogues and the scheduler sweeps);
  2. a repository is called by id or for "all" without the practice, outside a short list of reviewed places;
  3. hand-written SQL on a `clinic_` table has no practice filter beyond the reviewed counts per file (shared question library and growth references are shared by design);
  4. a Clinic endpoint has no permission check (the only public one is the document verification check);
  5. a read of one record by id is neither access-logged nor on the explained list;
  6. the log is not wired to every Clinic GET, or skips more than the access-log screen itself.
- `ClinicAccessLogServiceTest` covers the three new record types.

**What this does not do**
- The tests read source text. They do not run a request through Spring or the database, and they cannot see a filter that is present in the text but bypassed by logic (for example `1=1 OR`). Mutation checks confirmed this limit.
- Only reads of one record are logged. List and search screens are not.
- **Known gap, not fixed:** rendering a letter template with a patient or consultation id in the query is not logged, and can fill patient fields. It is on the explained list in the test, so it shows up in review. Also not logged: question groups, visit-type groups and stages, practitioner time-off and working hours, and the letterhead logo (no patient data).
- No cross-practice leak was found in the review. The review is not a security assessment.

## 0995 — AI switch screen, and the lab AI button follows it (web only, no migration)

A new "AI help" entry under Practice setup (CLINIC_ADMIN only). It says in plain words what is sent to the outside provider (the lab name, the time the sample was taken and the result values) and what never is (the patient's name, ID number or contact details, or the uploaded file's name). It shows Switched off or Switched on. To switch on, an administrator ticks that they understand and that their patient consent and provider agreement are in place, then presses Switch on; Switch off is one click. A refusal from the server is shown. On a patient's lab results, the AI button is hidden while the practice has AI off (and while the setting is loading or the user may not see it), and the box says it is switched off and where to turn it on. The screen no longer sends the patient's name to the server at all.
- New: `AiSettingsTab.tsx`, `labAi.ts`; changed `LabsTab.tsx`, `ClinicPage.tsx`, the Clinic menu.
- Checks: 10 new tests in `AiSettingsTab.test.tsx`; 24 mutations all caught (3 missed at first: one test added for saving-in-progress, one for the wording, one equivalent mutant removed); Clinic and navigation suites 128 files, 836 tests; tsc 38 (same as before). Not run: a real browser. The tick-box wording is mine; no legal claim is made.

## 0994 — AI help with lab results is off unless the practice switches it on (server only, migration V1498)

Closes CLN-03. Before this, the "interpret with AI" button on a lab result sent the patient's name (typed into the request) and the result values to an outside AI provider whenever a provider key was set on the server.
- New table `clinic_ai_settings` (one row per practice, `lab_ai_enabled`, off when there is no row). Existing practices are therefore **off** after this patch.
- `GET /api/v1/clinic/ai-settings` (CLINIC_ADMIN or CLINIC_RESULT_INTERPRET) and `PUT /api/v1/clinic/ai-settings` (CLINIC_ADMIN only). Each change is audited (`CLINIC_LAB_AI_ENABLED` / `CLINIC_LAB_AI_DISABLED`).
- `POST /lab/results/{id}/interpret-ai` now refuses with a clear message while the switch is off, before it reads the result or contacts the provider. When it is on, each interpretation saved is audited (`CLINIC_LAB_AI_INTERPRETED`, the result id only).
- What is sent is built in one place (`ClinicAiRules.labPrompt`): the lab source, the collection time and the result values. Never the patient's name, ID or contact details, and never the uploaded file's name (it can carry a name). The `patientFullName` request parameter is still accepted by the endpoint so the current screen does not break, but it is ignored.
- Screens for this are in 0995. Consent from the patient, and a processor agreement with the provider, are for the practice to settle; this switch does not make that decision for them. This patch makes no legal or POPIA conformity claim.
- Checks: `ClinicAiRulesTest` 5 pass; 27 mutations all caught (one missed at first, fixed); V1498 run twice on a scratch Postgres, with the upsert and the default tried. Not run: Maven, and the service and controller against Spring (checked by reading and source tests only).
