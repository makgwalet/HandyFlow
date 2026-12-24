# Clinic changelog

Newest first. The plan this follows is `10-CLINIC-MODULE-PLAN` (P0 list). Clinic stays parked for new features until the owner unparks it; these are fixes.

## 0994 — AI help with lab results is off unless the practice switches it on (server only, migration V1498)

Closes CLN-03. Before this, the "interpret with AI" button on a lab result sent the patient's name (typed into the request) and the result values to an outside AI provider whenever a provider key was set on the server.
- New table `clinic_ai_settings` (one row per practice, `lab_ai_enabled`, off when there is no row). Existing practices are therefore **off** after this patch.
- `GET /api/v1/clinic/ai-settings` (CLINIC_ADMIN or CLINIC_RESULT_INTERPRET) and `PUT /api/v1/clinic/ai-settings` (CLINIC_ADMIN only). Each change is audited (`CLINIC_LAB_AI_ENABLED` / `CLINIC_LAB_AI_DISABLED`).
- `POST /lab/results/{id}/interpret-ai` now refuses with a clear message while the switch is off, before it reads the result or contacts the provider. When it is on, each interpretation saved is audited (`CLINIC_LAB_AI_INTERPRETED`, the result id only).
- What is sent is built in one place (`ClinicAiRules.labPrompt`): the lab source, the collection time and the result values. Never the patient's name, ID or contact details, and never the uploaded file's name (it can carry a name). The `patientFullName` request parameter is still accepted by the endpoint so the current screen does not break, but it is ignored.
- Not done: the screen still shows the button when the switch is off (it will show the refusal message), and there is no screen to switch it on yet (next patch). Consent from the patient, and a processor agreement with the provider, are for the practice to settle; this switch does not make that decision for them. This patch makes no legal or POPIA conformity claim.
- Checks: `ClinicAiRulesTest` 5 pass; 27 mutations all caught (one missed at first, fixed); V1498 run twice on a scratch Postgres, with the upsert and the default tried. Not run: Maven, and the service and controller against Spring (checked by reading and source tests only).
