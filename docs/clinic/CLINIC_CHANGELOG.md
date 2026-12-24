# Clinic changelog

Newest first. The plan this follows is `10-CLINIC-MODULE-PLAN` (P0 list). Clinic stays parked for new features until the owner unparks it; these are fixes.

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
