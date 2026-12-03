# CRM: developer guide

For someone changing the CRM. Read [02](02-ARCHITECTURE.md) first for the picture; this page is the practical side.

## Where things are

| What | Where |
|---|---|
| Back end | `platform/src/main/java/za/co/handyflow/platform/crm` |
| Controllers (26) and the module guard | `crm/api` |
| Services, schedulers, rule classes | `crm/application/internal` |
| Entities (44) | `crm/domain/model` |
| Repositories (26) | `crm/domain/repository` |
| Request and response shapes (84) | `crm/dto` |
| What other modules may use | `CrmFacade`, `CustomerSummary`, `CustomerGate` at the module root |
| Migrations | `platform/src/main/resources/db/migration` (files with `crm`, `customer` in the name) |
| Front end | `handyflow-web/src/pages/customers` |
| Tests | `platform/src/test/java/.../crm`, `handyflow-web/src/pages/customers/*.test.ts` |

## The patterns used throughout

**Rule classes.** Decisions that can be written as "given these values, allow or refuse, and say why" live in small classes named `*Rules` (`CustomerUpdateRules`, `ErasureRules`, `MergeRules`, `WebhookRules`, `OpportunityRules`, `SegmentRules` and others). They hold no database access, so they are testable without a database. When adding a rule, put it in a `*Rules` class first and call it from the service. The refusal text is written for the person who will read it; keep it so.

**Services own transactions.** A service method that changes data is `@Transactional`. Anything that must happen *after* the change is committed (webhook wake-up, workflows) is registered to run after commit, and runs in its own `REQUIRES_NEW` transaction so a failure there cannot undo the change.

**Exceptions become HTTP answers** through `GlobalExceptionHandler`:

| Throw | Answer |
|---|---|
| `IllegalArgumentException` | 400, the message is shown to the user |
| `IllegalStateException`, `ConflictException` | 409 |
| `NotFoundException` | 404 |
| `ResponseStatusException` | the status you set |
| `HandyFlowException` | status with a code |
| optimistic lock failure | 409 |

Write the message for a person, not for a log. Use 404 for "not found in this account", never for "forbidden".

**Every query carries the account id.** Take it from the security context (`TenantContext`), never from the request body. A repository method without `tenantId` in its signature is a mistake.

**Soft delete.** Customers, contacts, opportunities, webhooks, workflows, scoring and routing rules, report schedules and campaigns use `deleted_at`. Queries must filter `deleted_at IS NULL` unless they are the "deleted" list. Unique indexes are partial for the same reason.

**Optimistic locking.** `@Version` on customers, contacts, consent records, opportunities, webhooks, workflows and campaigns. The front end sends the version it loaded; a stale save is a 409.

## Adding an endpoint

1. Add the method to the controller with `@PreAuthorize` naming a permission. **Every endpoint needs one**, except the public lead capture. Use the narrowest permission that fits; do not reach for `CUSTOMER_UPDATE` just because it is there (see [05](05-PERMISSIONS-AND-ACCESS.md) on how it grew too broad).
2. Put logic in a service, decisions in a `*Rules` class.
3. Add the request and response records to `dto`. Validate lengths and ranges there or in the rules; the limits table in [06](06-BUSINESS-RULES.md#limits-at-a-glance) should stay true.
4. If it changes data that other systems care about, queue a webhook message and fire workflows (see below).
5. If it is a sensitive action, write an audit line through `CrmAuditService`.
6. Regenerate the reference: `python3 docs/crm/tools/generate-reference.py`.
7. Add the call to `crmApi.ts` and, if the screen has rules of its own, to a `*.logic.ts` with a test.

## Adding a permission

Permissions are registered in the module's metadata and checked by name in `@PreAuthorize`. A new one needs a migration that grants it to the roles that should keep working, if you are splitting an existing permission (V1018 chose roles holding two manager permissions plus each ADMIN, which is a judgement, not a rule); otherwise nobody has it but `ADMIN`. Look at V1018 for a split done safely and at V1017 and V245 for single additions. The generator reads only permissions that are registered or used, so a typo shows up as a missing row in `05`.

## Webhooks and workflows from a change

When a customer, lead or opportunity changes in a way an integration should hear about:

1. In the same transaction, queue the message (the outbox, `WebhookMessageService`). Because it is written with the change, it cannot be lost and cannot be sent for a change that rolled back.
2. After commit, wake the dispatcher.
3. After commit, call the workflow service for the matching trigger.

If you add an event, add it to `WebhookEvent` and to the list in [15](15-INTEGRATIONS-GUIDE.md#what-a-message-looks-like), and decide what the payload carries. Note the existing inconsistency: `OPPORTUNITY_WON` carries customer data, while created and lost carry the opportunity (see [12](12-DECISIONS-AND-OPEN-ITEMS.md)). Do not copy it.

## Schedulers

Every scheduled job wraps its work in `SchedulerLease.runExclusively(name, maxHold, work)` so that two servers do not run it twice. Copy an existing one (`CustomerRetentionScheduler` is the simplest), give the lease a new name, and add the row to the job table in [02](02-ARCHITECTURE.md) and [08](08-OPERATIONS-RUNBOOK.md#the-scheduled-jobs). Handle each account in its own try block so one bad account does not stop the rest. Give the job a public `...Now()` method that skips the lease, for tests.

## The module boundary

`package-info.java` allows the CRM to depend on `shared`, `billing`, `notifications` only. Other modules must go through `CrmFacade` or `CustomerGate`. If you need a new thing from the CRM in another module, add a method to the facade and a record to return it; do not expose an entity. Spring Modulith's verification test fails the build on a violation, which is the point.

Do not make the CRM depend on a module that already depends on it (Fuel, Invoicing, Bookings and others): that is a cycle.

## Migrations

- Next free number: check the highest file in the folder across the **whole** platform, not only the CRM.
- Additive and repeatable: `IF NOT EXISTS`, nullable new columns or ones with defaults.
- Never edit one that has shipped. Fix with a new one.
- A `CHAR(n)` column under a `String` field stops start-up (Hibernate expects `varchar`). Use `VARCHAR`.
- Add a short comment at the top saying what it is for. V195 to V197 still carry a stale "rename this file" line; do not copy that.
- After adding a table, add its purpose to `TABLE_PURPOSE` in the generator, or `03` will list it with no description.

## Front end

- Section list: `CRM_SECTIONS` (18 sections, base path `/customers`). A new screen needs an entry and a route.
- Record page tabs: Overview, Contacts, Opportunities, Group, Follow-ups, Communications, Consent.
- Keep decisions in `*.logic.ts` next to the screen and test them with `vitest`; the screens are hard to test here.
- `crmApi.ts` re-exports helpers from `../fleet/apiShape`. That is borrowed, not owned; if you change Fleet's helper, the CRM moves with it.
- Saved views are kept in the browser's local storage per user, not on the server.

## Known traps

| Trap | What happens |
|---|---|
| Forgetting `tenantId` | Data from another account appears. Review every new repository method for it |
| `@Autowired(required=false)` fields in a few services | A missing bean becomes a quiet no-op, not a start-up error |
| Audit writes are swallowed on failure | An action succeeds without its audit line. Do not rely on the audit log as proof something did **not** happen |
| `CustomerCommunication` sits in `application/internal`, not `domain/model` | Entity in the wrong package; move it when convenient |
| Import creates customers directly | It does not route, fire workflows, queue webhooks, notify or audit. A change that must apply to every new customer must also be added to the import path |
| Inactivity sweep has no type filter | Leads are marked inactive too |
| Follow-up reminders for unassigned follow-ups | Marked as reminded; nobody is emailed |
| `app.frontend.url` | Defaults to localhost. Emails built in a test environment link there |
| Changing `app.security.encryption.key` | Encrypted webhook secrets stop decrypting |

## Before you push

- `./mvnw test` (at least the CRM tests and the Modulith check).
- `npx vitest run src/pages/customers`.
- Regenerate the reference, then run it with `--check`.
- Update [12](12-DECISIONS-AND-OPEN-ITEMS.md) if you chose between two reasonable behaviours, and [13](13-CHANGELOG.md) if you added a migration.
