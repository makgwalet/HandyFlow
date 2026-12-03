# Accountant: developer guide

How to change the module safely. Read [02-ARCHITECTURE.md](02-ARCHITECTURE.md) first.

Contents: [1 Ground rules](#1-ground-rules) · [2 Recipes](#2-recipes) · [3 Mistakes already made](#3-mistakes-that-have-already-happened-once) · [4 Checks before you commit](#4-checks-before-you-commit) · [5 Commits and patches](#5-commits-patches-and-the-plan-file) · [6 Regenerating the documentation](#6-keeping-these-documents-true)

---

## 1. Ground rules

1. **A business rule is a pure function in a `*Rules` class** with a test. The service loads facts, calls the rule, writes the result and an event.
2. **Every SQL statement filters on `tenant_id`**, and the tenant comes from `TenantContext`, never from the request.
3. **Never edit an applied migration.** Flyway checksums them. The next free number is **V1095**. Make migrations re-runnable (`IF NOT EXISTS`, `ON CONFLICT DO NOTHING`, `DROP TRIGGER IF EXISTS` before `CREATE TRIGGER`).
4. **New behaviour that changes what an existing user can do defaults to off or unchanged.** Grant new permissions to the roles that already did the job; add gates that start closed; make the built-in default reproduce the old behaviour.
5. **Preparer and approver are different people**, enforced on the server. Add the rule to the Rules class and the test to its test.
6. **Never silently overwrite what a past decision was based on.** Versioned rules, immutable records, events instead of updates.
7. **Check client access** (`ClientAccessService.require` or `.visible`) in any endpoint or service method that reaches a client by a route other than `/clients/{id}/...`.
8. **Hiding a button is not security.** Enforce on the server first, then hide.

## 2. Recipes

### 2.1 Add a permission

1. **Migration** (copy V1094's shape):

```sql
-- V1095__accountant_<thing>.sql
INSERT INTO permissions (id, name, description) VALUES
    (gen_random_uuid(), 'ACCOUNTANT_THING_MANAGE', 'One plain sentence of what it lets a person do')
ON CONFLICT (name) DO NOTHING;

UPDATE permissions p
   SET module_key = v.module_key, resource = v.resource, verb = v.verb,
       sensitivity = v.sensitivity, requires_second_person = v.requires_second_person, grantable_by = v.grantable_by
  FROM (VALUES
    ('ACCOUNTANT_THING_MANAGE', 'accountant', 'thing', 'MANAGE', 'SENSITIVE', false, 'ADMIN')
  ) AS v(name, module_key, resource, verb, sensitivity, requires_second_person, grantable_by)
 WHERE p.name = v.name;

-- Give it to roles that already do the equivalent job, so nobody's access changes in the way that matters
INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, np.id
  FROM role_permissions rp
  JOIN permissions p  ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_SIGNOFF'   -- the gating permission
  JOIN permissions np ON np.name IN ('ACCOUNTANT_THING_MANAGE')
ON CONFLICT DO NOTHING;
```

2. **Endpoint**: `@PreAuthorize("hasAuthority('ACCOUNTANT_THING_MANAGE')")`. Do **not** also accept `ACCOUNTANT_WRITE` or `ACCOUNTANT_READ`; the legacy permissions are being retired and `AccountantLegacyRetirementTest` fails any endpoint that accepts them without a replacement.
3. **Counts**: endpoints guarded only by new permissions leave the source-scan counts (59 write, 52 read) unchanged. If you do change them, update `AccountantPermissionSplitTest` / `AccountantReadSplitTest` and say why.
4. **Frontend**: gate the section or button with `usePermission('ACCOUNTANT_THING_MANAGE')`.
5. **IAM manifests**: add the permission to `docs/iam/E6_OWNER_MANIFEST.csv` (and the Administrator manifest only if Administrators are meant to hold it) and a line to `E6_MANIFESTS.md`. Both manifests are 424 lines today.
6. **Docs**: decide who should hold it and add it to [ROLE-TEMPLATES.md](ROLE-TEMPLATES.md); regenerate the catalogue (section 6).

### 2.2 Add a rule

1. Create `FooRules` in `application/internal` with static methods, no Spring, **no clock** (take `LocalDate today` as a parameter), returning a decision or `String problem` (null when fine).
2. Create `FooRulesTest` in the matching test package, plain JUnit. Cover each branch, each boundary and the "nothing changes by default" case.
3. Call it from the service. The service only loads facts and persists the result.

### 2.3 Add an endpoint

- Controller in `api/`, thin: read `TenantContext`, call a service, wrap in `ApiResponse`. Add `@Operation(summary = "...")`; the API reference is generated from it, so an endpoint without a summary shows "(no summary in code)".
- Path under `/api/v1/accountant`. If it names a client, put the client in the path (`/clients/{id}/...`) so the interceptor protects it.
- Errors: `new HandyFlowException(message, HttpStatus.X, "CODE")` with a code a screen or a person can act on. `ResourceNotFoundException` takes **two** arguments: `(resourceName, identifier)`.

### 2.4 Add a table

- Follow the style of the neighbouring migration: `tenant_id UUID NOT NULL`, a primary key, `created_at`, `CHECK` constraints for allowed values, an index on `tenant_id` and the lookup column.
- For anything that must never change, add a `BEFORE UPDATE OR DELETE` trigger that raises an exception (copy `acc_risk_assessments_immutable`). Remember the consequence: it blocks the cascade from a parent delete.
- Prefer SQL with `JdbcTemplate` over a new JPA entity; if you do add an entity it must match the table exactly (`ddl-auto: validate`). A name shared with another module's entity needs `@Entity(name = "...")`.
- Add the table to `TABLE_PURPOSE` in `docs/accountant/tools/generate-reference.py`, or the generator warns that it is undocumented.

### 2.5 Add a scheduled job

```java
@Component @RequiredArgsConstructor
public class ThingScheduler {
    private final ThingService service;
    private final SchedulerLease lease;                       // use it: the existing accountant jobs do not, and they should

    @Scheduled(cron = "0 50 5 * * *", zone = "Africa/Johannesburg")
    public void run() {
        lease.runExclusively("accountant-thing", Duration.ofMinutes(30), () -> {
            try { service.captureAll(LocalDate.now()); }
            catch (RuntimeException e) { log.error("ThingScheduler failed", e); }
        });
    }
}
```

Isolate one practice's failure from the others inside `captureAll`. Stagger the minute so jobs do not start together. Add it to the table in section 17 of [06-BUSINESS-RULES.md](06-BUSINESS-RULES.md#17-scheduled-jobs) and [08-OPERATIONS-RUNBOOK.md](08-OPERATIONS-RUNBOOK.md#4-scheduled-jobs).

### 2.6 Add a screen

1. `pages/accountant/FooTab.tsx` and `foo.logic.ts` with `foo.logic.test.ts` for anything that is a decision or a format.
2. Import shared pieces from `./ui` and the `components/ui` set. Use theme tokens, not literal colours.
3. Register the section in `navigation/moduleSections.ts` (`ACCOUNTANT_SECTIONS`, with `anyPermission` if it is gated) and add the case in `AccountantPage.tsx`.
4. **Use `import { type X }` for interfaces and type aliases.** Vite 8 treats a type-only name imported as a value as a runtime error that `tsc` does not see.
5. Show status as words (a chip with text), not colour alone; put every input inside its label; announce errors with the shared `Notice`.

### 2.7 Add a gate that starts off

Follow tax invoices (V1089): a settings row with flags defaulting to false, a service method that returns the list of what is missing, an endpoint that refuses to switch on while the list is non-empty (409 `GATE_CLOSED` with the list), and a screen that shows the list. Every path that uses the feature re-checks the gate.

### 2.8 Add a versioned rule set

Follow risk rules (V1094): a sets table with `version`, `status`, `effective_from`, proposer and decider, a children table for the content, an events table, a "named approver" setting, and a `state(...)` that reads `*_PENDING_APPROVAL` until a set is approved. Approved versions are never updated; a change is a new version. Anything computed from a set stores the version it used.

## 3. Mistakes that have already happened once

| Mistake | Symptom | Prevention |
|---|---|---|
| `new ResourceNotFoundException("text")` with one argument | Compile error on every call | Two arguments: `(resourceName, identifier)` |
| Stubbing a generic method with `when(x.visible(any(), any(), any())).thenReturn(List.of())` | `no suitable method found for thenReturn(List<AccClient>)` | `doReturn(List.<AccClient>of()).when(x).visible(any(), any(), any())` |
| Two `@Service` classes with the same simple name in different modules | App will not start: `ConflictingBeanDefinitionException` | Explicit bean name, e.g. `@Service("accountantBranchService")`; `BeanNameClashTest` fails first |
| A type imported as a value in a `.tsx` file | The screen fails to load in Vite although `tsc` passes | `import { type X }` |
| Editing an applied migration to fix a comment | Flyway checksum failure | Leave it; add a new migration or a doc note |
| Putting a `Collectors` result into the wrong generic type (`List<Object>`) | Compile error | Build the string with a loop or a typed collector |
| A regex that tried to promote a button but `=>` broke `[^>]*` | Primary styling missing | Match whole `<button>...</button>` spans, or edit by hand |
| Global CSS reset removed heading weight and list bullets | Headings and lists looked wrong inside the module | Use `.hf-acc-h` and `.hf-acc-list` |
| Writing a pure rule that reads `LocalDate.now()` | Untestable and flaky near midnight | Pass `today` in |
| Counting `@Test` with a simple search | Missed `@org.junit.jupiter.api.Test` | The generator's regex accepts both |

## 4. Checks before you commit

From `platform/`:

```
mvn test-compile                                         # all main and test sources
mvn test -Dtest='Accountant*Test,BeanNameClashTest'      # source scans and service tests
mvn test -Dtest='*RulesTest'                             # every rules test
```

From `handyflow-web/`:

```
npx tsc --noEmit -p .
npx vitest run src/pages/accountant
```

If the change touched a migration, apply it to a scratch PostgreSQL **twice** and confirm the second run is clean; run the SQL your service will run against it. If the change touched a screen, render it (a real browser, light and dark, desktop and phone width). Both caught real defects that unit tests did not.

Then `python3 docs/accountant/tools/generate-reference.py --check`.

## 5. Commits, patches and the plan file

- One focused commit per change. The message says what and why, and ends with the project's attribution lines.
- Patches are applied in order, so a patch must apply on top of the previous one. Generate with `git format-patch -1 -o <dir> --start-number N`.
- `docs/accountant/ACCOUNTANT-AUDIT-AND-UPGRADE-PLAN.md` is the **decision and delivery log**: add a section (before "3. Gaps found") for each change, saying what it does, what it does not do, what was tested and what was **not** run. It is history; the numbered documents describe the system as it is.

## 6. Keeping these documents true

Three of the documents are generated from the code and cannot drift if you regenerate them:

```
python3 docs/accountant/tools/generate-reference.py          # rewrite them
python3 docs/accountant/tools/generate-reference.py --check  # exit 1 when out of date
```

| Generated | From |
|---|---|
| `04-API-REFERENCE.md` (whole file) | controllers: verbs, paths, `@PreAuthorize`, `@Operation` summaries |
| The table dictionary in `03-DATA-MODEL.md` | `CREATE TABLE` and `ADD COLUMN` in the migrations, plus the descriptions in the script |
| The permission catalogue in `05-PERMISSIONS-AND-ACCESS.md` | permission inserts and metadata in the migrations, plus endpoint counts |
| The test inventory in `10-TESTING.md` | test sources |

The other documents are written by hand and are true on the date of their last change. When you change a rule, change [06-BUSINESS-RULES.md](06-BUSINESS-RULES.md) in the same commit. When you change who can do what, change [05-PERMISSIONS-AND-ACCESS.md](05-PERMISSIONS-AND-ACCESS.md), [ROLE-TEMPLATES.md](ROLE-TEMPLATES.md) and the walk-through in [07-USER-GUIDE.md](07-USER-GUIDE.md).
