# CRM: testing

What is tested, how to run it, and, as importantly, what has **not** been run. Read this before trusting a green result.

## How the tests are built

| Kind | What it is | Strength | Weakness |
|---|---|---|---|
| **Plain** | JUnit with hand-made stand-ins for repositories and services; no Spring, no database | Fast, runs anywhere, pins a rule (a limit, a refusal, the order of steps) | Cannot catch a wrong column name, a bad query, a missing bean or a transaction that does not behave as the code assumes |
| **Wiring (plain)** | Classes named `*WiringTest`: build the real service with stand-ins and check that the parts call each other in the right way (for example that erasure wipes before it deletes) | Catches a call dropped in a refactor | Same limits as plain |
| **Mockito** | Mocks that record calls | Same | Same |
| **Front end** | `vitest` on the `*.logic.ts` helpers next to each screen | Pins the pure rules: filters, sums, labels, sorting | Screens themselves are not rendered in this environment (see below) |

**No test in this module starts Spring or talks to PostgreSQL.** The inventory below shows the "Runs in" column; if it ever shows something other than plain, the suite has changed and this page should be updated.

## How to run them

```bash
# Back end, CRM only
cd platform
./mvnw test -Dtest='za.co.handyflow.platform.crm.**.*Test'

# One class
./mvnw test -Dtest=CustomerGateTest

# Front end, CRM screens only
cd handyflow-web
npx vitest run src/pages/customers
```

The module boundary rule (`allowedDependencies`) is checked by the Modulith verification test the platform already has; run the whole suite before a release so that test sees it.

## What has been run, and where

| Check | Status |
|---|---|
| Back end unit tests | Written to run with the project's Maven build. In the sandbox used to write this documentation, **Spring and Hibernate cannot be started**, so the full build and Modulith verification were not run there. Run `./mvnw test` locally |
| SQL in `check-crm-health.sql` and `check-crm-permissions.sql` | Run against a **stand-in schema** with the CRM's column names, not against the real database. Run them on a copy first |
| Generated pages (`04-API-REFERENCE.md` and the marked blocks in 03, 05, 10) | Produced by `tools/generate-reference.py` from the source files. `--check` confirms they are current |
| Front end tests | Logic tests run; tests that need a browser DOM fail with "window is not defined" in the sandbox. **That failure is older than this work** and not caused by the CRM |
| Screens | Not looked at in this work. The user guide says where it was unsure |
| Start-up against the real database | Not run. Hibernate's column check (see [08](08-OPERATIONS-RUNBOOK.md#deploying)) is the first thing that will tell you if an entity and a migration disagree |

## What is covered, and what is thin

Well covered by rule tests: the gate on blocked customers, update rules (what may change on an active customer), erasure order and refusals, POPIA export, webhook secret handling, workflow isolation (a failing workflow must not undo the change), routing lock, segment scale, matching ids, pipeline.

Thin or untested:

- Webhook **sending** end to end (signing, pinned address, no redirect) is covered by unit pieces, not by a real HTTP receiver.
- Scheduled jobs: the loops are covered where they have logic; the lease and the schedule times are not.
- Import with large files and odd encodings.
- Lead capture under the real rate-limit filter.
- Permission checks on each endpoint: there is no test that walks all 130 endpoints and confirms each has the permission this documentation says. `05-PERMISSIONS-AND-ACCESS.md` is generated from the annotations, so it is accurate to the code, but nothing proves the code is *right*.
- Anything involving a real browser.

## Before a release: a manual check

1. `./mvnw test` and `npx vitest run` pass (apart from the known DOM failures).
2. Start the application against a copy of production data; confirm it starts cleanly.
3. Run `check-crm-health.sql` on the copy.
4. Work through the checklist in [07](07-USER-GUIDE.md#walk-through-checklist) with the test data in `tests/CRM-TEST-DATA-PACK.md`.
5. Send a test message from a webhook to a receiver you control and verify the signature.
6. Submit a test lead through the public form and confirm answer `CREATED`, then again for `ATTACHED`.

## Test inventory (generated)

Regenerate with `python3 docs/crm/tools/generate-reference.py`.

<!--GEN:TESTS-->
#### Backend (`platform/src/test/java/.../crm`)

| Test class | Tests | Runs in |
|---|---|---|
| `ConvertMatchRulesTest` | 13 | plain (0968) |
| `ConvertMatchWiringTest` | 4 | plain (0968) |
| `CrmDeletedListWiringTest` | 1 | plain |
| `CrmErasureWiringTest` | 3 | plain |
| `CrmIntegrityWiringTest` | 2 | plain |
| `CrmMarketingSyncWiringTest` | 1 | plain |
| `CrmMatchingIdsWiringTest` | 2 | plain |
| `CrmPipelineWiringTest` | 2 | plain |
| `CrmPopiaExportWiringTest` | 3 | plain |
| `CrmRoutingLockWiringTest` | 1 | plain |
| `CrmSegmentScaleWiringTest` | 2 | plain |
| `CrmTaskMineWiringTest` | 2 | plain |
| `CrmWebhookSecretWiringTest` | 3 | plain |
| `CrmWorkflowIsolationWiringTest` | 2 | plain |
| `CustomerGateTest` | 5 | plain |
| `CustomerUpdateRulesTest` | 4 | plain |
| `DuplicateScaleTest` | 3 | plain |
| `ErasureRulesTest` | 2 | plain |
| `TagRulesTest` | 3 | plain |
| `CrmModuleGuardWiringTest` | 3 | plain |
| `CrmPermissionSplitWiringTest` | 4 | plain |
| `AuditCsvRulesTest` | 6 | plain |
| `AuditRulesTest` | 3 | plain |
| `BulkRulesTest` | 9 | plain |
| `CampaignRulesTest` | 10 | plain |
| `ContactServiceTest` | 5 | Mockito (needs Maven) |
| `ConversionRulesTest` | 4 | plain |
| `Crm360WiringTest` | 5 | plain |
| `CrmCaptureWiringTest` | 7 | plain |
| `CrmExportWiringTest` | 6 | plain |
| `CrmFacadeImplAddressTest` | 3 | Mockito (needs Maven) |
| `CrmImportWiringTest` | 6 | plain |
| `CrmLeadFlowTest` | 4 | plain |
| `CrmLinksTest` | 4 | plain |
| `CrmMailTest` | 3 | plain |
| `CrmOutboxRulesTest` | 7 | plain |
| `CrmSchedulerWiringTest` | 4 | plain |
| `CrmTaskEscalationSchedulerTest` | 5 | Mockito (needs Maven) |
| `CrmTaskServiceTest` | 6 | Mockito (needs Maven) |
| `CrmWebhookOutboxWiringTest` | 6 | plain |
| `CsvParserTest` | 10 | plain |
| `CsvRulesTest` | 6 | plain |
| `CustomFieldRulesTest` | 5 | plain |
| `CustomFieldTypesTest` | 6 | plain |
| `CustomerFilterTest` | 8 | plain |
| `CustomerSortRulesTest` | 6 | plain |
| `DuplicateMatcherTest` | 10 | plain |
| `DuplicateRulesTest` | 4 | plain |
| `HierarchyRulesTest` | 4 | plain |
| `ImportFileTest` | 4 | plain |
| `ImportRowRulesTest` | 7 | plain |
| `InvoiceBalanceRulesTest` | 8 | plain |
| `LeadAttributionTest` | 5 | plain |
| `LeadCaptureRulesTest` | 5 | plain |
| `LeadRulesTest` | 7 | plain |
| `MergeRulesTest` | 12 | plain |
| `OpportunityCsvRulesTest` | 8 | plain |
| `OpportunityRulesTest` | 6 | plain |
| `PinnedPostTest` | 5 | plain |
| `ReportRulesTest` | 5 | plain |
| `RetentionWordingTest` | 3 | plain |
| `SegmentCsvRulesTest` | 5 | plain |
| `SegmentCustomFieldRulesTest` | 7 | plain |
| `SegmentPlanTest` | 5 | plain |
| `SegmentRulesTest` | 9 | plain |
| `SourceReportTest` | 3 | plain |
| `TargetProgressTest` | 3 | plain |
| `WebhookMessageWiringTest` | 6 | plain |
| `WebhookRetryTest` | 4 | plain |
| `WebhookRulesTest` | 6 | plain |
| `WebhookSigningTest` | 3 | plain |
| `WorkflowMessageRulesTest` | 3 | plain |
| `WorkflowRulesTest` | 4 | plain |
| `CustomerSearchTermsTest` | 6 | plain |
| `CustomerStageRulesTest` | 8 | plain |
| `CrmCreateToWinIntegrationTest` | 3 | plain |
| **Total** | **360** | 70 plain classes, 4 Mockito classes |

#### Frontend (`handyflow-web/src/pages/customers`)

| Test file | Tests |
|---|---|
| `Audit.test.tsx` | 8 |
| `AuditExport.test.tsx` | 4 |
| `Bulk.test.tsx` | 23 |
| `Campaigns.test.tsx` | 19 |
| `Contacts.test.tsx` | 11 |
| `CrmSections.test.ts` | 4 |
| `CustomFields.test.tsx` | 9 |
| `CustomerAddress.test.ts` | 4 |
| `CustomerRecord.test.tsx` | 9 |
| `Dashboard.test.tsx` | 5 |
| `Deleted.test.ts` | 3 |
| `Duplicates.test.tsx` | 7 |
| `Erasure.test.tsx` | 1 |
| `Export.test.tsx` | 3 |
| `Filters.test.ts` | 8 |
| `Forecast.test.tsx` | 6 |
| `ImportFile.test.ts` | 11 |
| `Integrations.test.tsx` | 13 |
| `Merge.test.tsx` | 14 |
| `MoreFields.test.tsx` | 16 |
| `Opportunities.test.tsx` | 25 |
| `OpportunityExport.test.tsx` | 4 |
| `Pipeline.test.tsx` | 36 |
| `PipelineDrag.test.tsx` | 5 |
| `PipelineNarrow.test.tsx` | 3 |
| `Reports.test.tsx` | 9 |
| `SavedViews.test.tsx` | 7 |
| `ScoringRouting.test.tsx` | 16 |
| `Segments.test.tsx` | 14 |
| `SimilarName.test.ts` | 2 |
| `StageSelector.test.tsx` | 3 |
| `TableExport.test.tsx` | 5 |
| `TableExportWiring.test.ts` | 1 |
| `Tags.test.ts` | 3 |
| `TaskExport.test.ts` | 7 |
| `Tasks.test.tsx` | 16 |
| `Team.test.tsx` | 13 |
| `Workflows.test.tsx` | 11 |
| **Total** | **358** |
<!--/GEN:TESTS-->
