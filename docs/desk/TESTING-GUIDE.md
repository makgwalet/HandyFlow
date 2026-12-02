# Desk testing guide

What tests exist for Desk, how to run them, what they do and do not prove, and a manual acceptance checklist. Counts were taken on 2026-12-02 by counting `@Test` annotations and `it(` calls, so treat them as approximate.

## 1. How to run

| What | Command (run from the folder shown) |
|---|---|
| All backend tests | `mvn test` (from `platform/`) |
| Only Desk backend tests | `mvn test -Dtest='Desk*Test,PublicTicketIntakeTest'` (from `platform/`) |
| Compile tests only | `mvn test-compile` (from `platform/`) |
| Desk frontend tests | `npx vitest run src/pages/desk` (from `handyflow-web/`) |
| Frontend type check | `npx tsc -p tsconfig.app.json --noEmit` (from `handyflow-web/`; about 3 minutes). `npx tsc --noEmit` at the root checks nothing because the root tsconfig lists no files |
| Frontend baseline | Two unused-variable errors in `src/pages/fuel/TanksTab.tsx` exist already and are not Desk's |

## 2. Backend tests

About 240 annotated tests in `platform/src/test/java/za/co/handyflow/platform/desk/` (and `desk/usage`). They fall in two kinds.

**Pure rule tests** (no Spring, no database): fast, exact, the best protection for the rules in [BUSINESS-RULES.md](BUSINESS-RULES.md).

| Test class | Rule it pins down |
|---|---|
| `DeskStatusRulesTest` | allowed status actions |
| `DeskPriorityMatrixTest` | built-in grid and overrides |
| `DeskBusinessTimeTest` | working-time arithmetic across weekends, holidays, DST |
| `DeskSlaWarningsTest` | warning thresholds |
| `DeskTicketNumbersTest` | number format and parsing |
| `DeskReopenRulesTest`, `DeskFollowUpsTest` | reopen window, follow-up copy |
| `DeskVisibilityTest`, `DeskVisibilitySqlTest` | who sees a ticket; SQL placeholders match arguments |
| `DeskAttachmentRulesTest` | size, count, type and name rules |
| `DeskKbRulesTest`, `DeskCsatRulesTest`, `DeskInboundEmailTest`, `DeskCategoryRulesTest`, `DeskProfilesTest` | knowledge base moves and search, rating rules, reply-address parsing and quote stripping, category checks, profile types |
| `DeskRecordRulesTest`, `DeskReportRulesTest`, `DeskAutomationRulesTest` | problem/change/incident flows, report limits, automation validation |
| `DeskUsageRulesTest` | meters, thresholds, rollout list |
| `PublicTicketIntakeTest` | anonymous input forcing and checks |

**Service tests with Mockito** (the service is built with mocked repositories): `DeskServiceSafetyTest`, `DeskSlaServiceTest`, `DeskTicketSlaPauseTest`, `DeskAccessTest`, `DeskAttachmentServiceTest`, `DeskCatalogueServiceTest`, `DeskKbServiceTest`, `DeskCsatAndInboundTest`, `DeskRecordServiceTest`, `DeskReportServiceTest`, `DeskAutomationServiceTest`, `DeskUsageServiceTest`, `DeskPlatformServiceTest`. They check what the service decides and calls, for example that an anonymous caller cannot set priority, that a closed ticket refuses edits, that a cross-company assignee is refused, that status changes are audited.

## 3. Frontend tests

70 tests: `desk.logic.test.ts` (57; form rules, wording, ids, usage words, reopened labels, update text), `portal.logic.test.ts` (12; portal form checks), `CatalogueRequestForm.test.ts` (1). They test the pure functions that mirror server rules. The React screens themselves have no component tests; they were checked by type-checking and by looking at screenshots of the real app against made-up data (patch 0294: Tickets, Problems & changes, one problem, Reports, Automation, Categories; light, dark and phone widths).

## 4. What is not covered by any automated test

| Area | Why it matters |
|---|---|
| Real PostgreSQL behaviour: migrations, the counter updates, the usage trigger, the report SQL (grouping, percentile, ageing), `DeskVisibilitySql` against real rows | Mockito tests never run SQL. The visibility SQL and the repository query state the same rule twice and nothing compares them |
| Concurrent ticket creation | Needs a database; the counter design is meant to prevent collisions but is untested under load |
| SLA across a real daylight-saving change on a live calendar | Pure arithmetic is tested; the service wiring is not |
| Malicious uploads against a real scanner | Rules tested; ClamAV integration is not |
| Email delivery, links and reply addresses on a real provider | Nothing was sent |
| Duplicate webhook deliveries from a real mail provider | Guard tested in isolation |
| The automation listener after a real commit (portal and staff paths) | Needs the Spring context |
| Screens in a browser: create/edit forms and dialogs, Changes and Major incidents tabs, portal rating card, ticket detail linked-records and rating rows, empty states in dark and phone | Not visually checked |
| Rate limits through a proxy | See OPERATIONS-RUNBOOK section 5 |
| Load and large data (thousands of tickets) | The ticket list loads at most 200 and filters text in the browser; reports are not performance-tested |

**What "not run" means.** The author could compile and run the pure rule classes on their own, but not the Spring services, controllers, SQL or the Mockito tests (Maven Central was not reachable from the authoring workspace at the time). The first full `mvn test` on a real build is therefore the real check; expect to fix a few compile or wiring errors. This has happened before in this project (misplaced classes, missing imports).

## 5. Adding tests (house rules)

1. A new rule goes into a pure class in `domain/model` with a test class beside it in the mirrored test package.
2. A new service behaviour that decides something (refuse, allow, audit, email) gets a Mockito test that asserts the decision and the side effect.
3. Classes under test that rely on Lombok (`log`, generated getters) must live in `src/main`: a class misplaced in `src/test` lost its generated members and broke the build (this happened to `PublicApiService` and `WebhookSendGuard`). A test that reads a source file by path (for example `WebhookSendGuardTest`) must point at `src/main`.
4. Anything touching visibility must include a case for a confidential ticket and for a person with only `DESK_READ`.
5. Anything public must include a case showing internal notes, unshared files and internal settings are not returned.

## 6. Manual acceptance checklist

Use a test company with at least three users: an administrator (`DESK_ADMIN`, `DESK_MANAGE`, `DESK_VIEW_ALL`), an agent (`DESK_READ`, `DESK_MANAGE`, `DESK_VIEW_ALL`) and a reader (`DESK_READ` only). Tick each line.

### A. Tickets and lifecycle
- [ ] Create a ticket with impact HIGH and urgency HIGH: priority URGENT. Choose NORMAL instead: a reason is required and shown afterwards.
- [ ] Reference looks like `<PREFIX>-<year>-000001`; the next is `000002`.
- [ ] Start, Wait for client (clock paused), Start again (deadline moved out by the wait), Resolve, Close.
- [ ] From Closed, the screen offers Re-open only; closing a closed ticket is refused.
- [ ] Ticket type list shows only the profile's types; switching profile changes it.

### B. SLA
- [ ] Details show first-response and resolution deadlines and the clock mode.
- [ ] With working hours on and a ticket created after hours, the deadline starts at the next opening.
- [ ] A ticket created before turning the switch on keeps around-the-clock deadlines.
- [ ] A warning rule at a low percent produces one email per ticket, and an entry in SLA history; running the sweep again does not duplicate it.
- [ ] A missed deadline is flagged within an hour and appears in "SLA breaches".

### C. Portal
- [ ] Submit a request signed out; reference and tracking link appear; the form cannot set priority.
- [ ] Reply on the tracking page; staff see it; internal notes never appear to the customer.
- [ ] Reply to a request resolved 2 days ago: it reopens. Reply to one resolved 30 days ago (window 7): a follow-up ticket appears and both link.
- [ ] Reply to a closed request: follow-up created.
- [ ] Rate a resolved request; staff see the rating; a rating link from the email does nothing until confirmed.
- [ ] Twenty-one submissions in an hour from one address: the 21st is refused with a clear message.

### D. Files
- [ ] Staff upload a PDF, share it: the customer sees it; hide it: they do not.
- [ ] A `.exe` renamed `.pdf` is refused; a file over 10 MB (staff) or 5 MB (customer) is refused; 21st file on a ticket is refused.
- [ ] Downloads save rather than open.

### E. Visibility and confidential
- [ ] The reader sees only tickets they created, are assigned, approve, or that belong to their team.
- [ ] Put a ticket in a team the reader belongs to: they now see it.
- [ ] Mark a ticket confidential with category HR: the agent (VIEW_ALL, not creator) gets "not found"; the creator and the access-list person see it; a `DESK_CONFIDENTIAL` holder sees it and the access log.
- [ ] Summary counts and reports for the agent exclude the confidential ticket.
- [ ] The confidential ticket cannot be linked to a problem record.

### F. Catalogue, approvals, knowledge base
- [ ] Create a catalogue item with an approver and a 3-question form; raise it from the portal; it shows waiting for approval; Start and Resolve are hidden; approve it; the requester is emailed.
- [ ] Decline needs a reason; closes the ticket; the requester cannot approve their own request.
- [ ] Draft article is invisible on the portal; publish it; it appears and is searchable; archive it; it disappears.

### G. Problems, changes, incidents
- [ ] Create a problem; Known error needs a workaround; Resolved needs root cause and resolution.
- [ ] A change cannot be sent without plans and a window; a normal change needs the approver; the requester cannot approve it.
- [ ] On a plan without change management, creating a change is refused with a plan message.
- [ ] Two browsers edit one record: the second is asked to reload.

### H. Automation and reports
- [ ] A rule "new tickets with 'invoice' → set category, assign team" fires on both staff-created and portal tickets (confirm in the run log).
- [ ] A rule does not fire on a confidential ticket.
- [ ] Reports: the period limit (366 days) and the future-date refusal work; the CSV is refused on a non-Enterprise plan; cells beginning with `-` or `=` are prefixed with an apostrophe.

### I. Plans and caps
- [ ] With a tier set, the plan screen shows meters; the warning strip appears above 80%.
- [ ] With hard caps off, nothing is ever refused. With them on (test company only), a staff ticket over the cap is refused and a portal ticket is still accepted.

### J. Platform inbox (HandyFlow staff)
- [ ] A non-granted admin gets 403; a granted one lists INTERNAL non-confidential tickets only; internal notes never appear; a file open needs the separate grant and reason and leaves a line in the company's thread; every action is in the access log.
