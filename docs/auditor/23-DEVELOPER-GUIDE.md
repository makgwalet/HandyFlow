# 23 — Developer guide

## 1. Where things are

| What | Firm | Business |
|---|---|---|
| Java | `platform/src/main/java/za/co/handyflow/platform/auditpractice` | `…/auditor` |
| Migrations | `platform/src/main/resources/db/migration/V1203`–`V1256` | `V241`, `V407`, `V412`–`V414`, `V1201`, `V1202` |
| Front end | `handyflow-web/src/pages/auditpractice`, `pages/auditor-practice` | `pages/external-audit`, `pages/settings/*Auditor*`, `pages/auditor-portal` |
| Tests | `platform/src/test/java/…/auditpractice` | `…/auditor` |
| Docs | `docs/auditor` | same |
| Menus | `handyflow-web/src/navigation/moduleSections.ts` | same |

## 2. Conventions (all enforced by review or test)

1. **Tenant from `TenantContext`, never from the request.**
2. **Literal SQL in each `jdbc` call, containing `tenant_id`.** Do not hold SQL in a variable; do not use stream `.count()` in files under the scan (use a loop).
3. Add each new firm service file name to the `FILES` list in `AuditPracticeTenantScopeTest`. Leave a service out **only** if it crosses tenants by design, and then document why in 11 §4.
4. **Bean names**: `@Service("auditPracticeXxxService")`, `@RestController("auditPracticeXxxController")`, `@Component("auditPracticeXxx…")`.
5. **Rules class first.** Put decisions in a pure `*Rules` class with a unit test; the service stays thin.
6. **Import service types explicitly** in controllers; wildcard imports of nested records alongside `org.springframework.web.bind.annotation.*` can clash.
7. **Immutability in the database**: add triggers for append-only tables and for the fields that must not change; test each refusal on a scratch database, **running the migration twice**.
8. **Re-runnable migrations**: `IF NOT EXISTS`, `ON CONFLICT DO NOTHING`, `CREATE OR REPLACE`, drop-then-create for triggers.
9. **Module rules**: `auditpractice` may use only `shared`, `billing`, `billing::*`. Check `package-info.java` before importing from another module. If you need something from another module, prefer a `shared` interface or a table-name read like 0647.
10. **Wording**: no legal conclusion, no standards claim. Prompts are plain and say who decides.
11. **Permissions**: reading = `AUDITPRACTICE_READ`; changing = `_MANAGE`; firm profile and staff = `_ADMIN`. Sensitive data (incidents, irregularities, export, access log) = manage.
12. **Front end**: put logic and wording in `auditPractice.logic.ts`; tests mock `apiClient` with `vi.hoisted`; start jsdom tests with `// @vitest-environment jsdom`; guard with `Array.isArray` when a mock returns one payload for every URL.
13. **No AI calls** in either module (owner decision).

## 3. Adding a feature (checklist)

1. Write the rule and its unit test.
2. Write the migration (twice-run test; refusals).
3. Write the service (literal SQL, `tenant_id`) and add it to the scope test.
4. Write the controller (`@PreAuthorize`, feature guard, unique bean name).
5. Add the front end panel and tests; run `tsc`.
6. Add an access log entry if it exposes a file or a record the inspection should be able to trace.
7. Add the item to the engagement export if it is a record type of an engagement.
8. Update: 04 changelog (with honest limits), 15 workflows (statuses), 22 limits, 16 or 17 guide, 19 manual script.
9. Regenerate 12 and 13 (below).
10. Commit with the trailers, make the patch, deliver.

## 4. Regenerating the generated documents

```
python3 docs/auditor/tools/mkapi.py    # writes 13-API-REFERENCE.md
python3 docs/auditor/tools/mkdata.py   # writes 12-DATA-MODEL.md
```

Run from anywhere; the scripts find the repo by their own location. `mkapi.py` reads `@RequestMapping`, `@Get/Post/Put/DeleteMapping` and `@PreAuthorize` text (a class-level `@PreAuthorize` or a private constant of authorities is understood). A method whose authority is built some other way shows `custom` or `PUBLIC`: check it by hand. `mkdata.py` lists `CREATE TABLE` names and `RAISE EXCEPTION` messages from the audit migrations and appends the hand-written area guide inside the script.

## 5. Build and test

See 19 §2. Spring and Lombok classes compile only with Maven; the build workspace used for most of this work could not run them, so the owner's `mvn` is the real check.

## 6. Applying patches (owner)

Patches are numbered `0xxx-*.patch` and apply in order with `git am -3` from the repo root. In PowerShell:

```
Get-ChildItem 0*.patch | Sort-Object Name | ForEach-Object { git am -3 $_.FullName; if ($LASTEXITCODE -ne 0) { Write-Host "STOP at $($_.Name)"; break } }
```

If a patch fails midway, run `git am --abort` before retrying, otherwise every later patch fails with "previous rebase directory still exists". Add `/0*.patch` to `.git/info/exclude` so patch files are not committed. If `git am` reports "Out of memory, malloc failed" the cause is the machine, not the patch (seen once on 0638; abort and retry succeeded).

## 7. Commit and patch convention

One logical change per patch; changelog entry appended to `04-CHANGELOG.md`; commit trailers:

```
Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01NHAyPeTJdKtRxxS1sFuLKG
```

## 8. Files outside these modules that patches have touched

`InternalAuditService` (0647: engagement check by table name), `WorkpaperController` (0643: access log call), `PbcService` and `ExportService` (0645), `RollForwardService` (0650), `EngagementService`, `MisstatementService`, `CommunicationService` (0648). Keep in mind when merging.
