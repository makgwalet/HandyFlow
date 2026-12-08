# Internal Audit: gaps and roadmap

Compares the module with the target in the Internal Audit product plan (the "IAMS" paper) and orders the work. The current state is in [01-CURRENT-STATE.md](01-CURRENT-STATE.md). Effort figures are estimates in patches of the size used for the Accountant upgrade (about 34 patches); they are not commitments.

## Principles

- Upgrade what exists; do not build a second system next to it.
- Never edit an applied migration. Next free migration when this was written: **V1095** (V1128 was the next free one when patch 0393 was made).
- A new permission is granted automatically to roles that already hold the permission it was split from, so nobody's access changes on the day it ships. Retiring the old permission is a separate, hand-run step.
- Internal Audit stays separate from the Auditor module. Sharing is explicit, read-only and for closed findings only.
- The software does not claim that a customer conforms to the IIA Standards, King IV or V, the PFMA or POPIA.

## Gap register

Priority: P0 must be dependable before serious production use, P1 needed to compete, P2 advanced, P3 differentiation.

| # | Gap | Priority | Evidence | Planned patch |
|---|---|---|---|---|
| G1 | Preparer can review and sign off own workpaper | P0 | 01, weakness 1 | 0382 (done) |
| G2 | No file hash or access log on workpaper files | P0 | 01, weakness 2 | 0383 (done) |
| G3 | Plan approval has no creator check | P0 | 01, weakness 3 | 0384 (done) |
| G4 | Risk override has no second person and no audit trail entry | P0 | 01, weakness 4 | 0384 (trail and post-approval restriction), 0393 (after plan approval a change needs a different approver; a one-person team can waive with a recorded reason). Before approval an override is still direct, which is the default you have not yet changed |
| G5 | Five coarse permissions | P0 | 01, weakness 5 | 0385 (first four split off), 0394 (ten more), 0399 (eight more: reports, programmes, quality, follow-ups, monitoring, actions, issuing, head-of-audit approvals); no endpoint depends on an old permission alone any more; guarded scripts to retire the old ones from roles exist (0398) and are applied by hand |
| G6 | Workpaper files stored in the database row, not Documents | P0 | 01, weakness 2 | later (needs a data move plan) |
| G7 | Flat universe | P0 | 01, weakness 6 | 0386 (hierarchy, type, owners, frequency) and 0395 (each area shows what the risk register says about it). Done, except entity scoping (G9) |
| G8 | No risk register or control entities | P0 | 01, weakness 7 | 0387 (register, library, mapping) and 0395 (control testing; the register informs the area level as advice). Done. The register does not change an area's assessed rating by itself, by design |
| G9 | Engagement not limited by assignment or entity | P0 | 01, permissions | 0400 (first part: a company switch, off by default, limits the engagement list and every route under an engagement to assigned people, creators and the head of audit). 0401 (the same limit on routes opened by the id of a finding, action plan, extension, workpaper, review note, sample, test, exception, report or quality review, and on the report, quality and follow-up lists). 0402 (dashboard, activity feed, validation queue, alert-to-finding link). Checked in 0449 and nothing to change: investigations are not tied to an engagement and already limit each case to its members, and no risk register, acceptance, override or heat map route refers to a finding, so there is no risk-to-finding link to limit. Decided (20:02 on 8 December): a shared platform entity model, not an audit-only one; the universe must not simply gain an `entity_id` column. 0455 (shared foundation, server only): organisations, legal entities, business units, entity relationships, user assignments and a status history, with country-aware registration and tax identifiers and two permissions, `ENTITY_READ` and `ENTITY_MANAGE`. 0456 (directory screen). 0457 (Internal Audit links, server only: universe items linked to entities and units, with `UNASSIGNED` kept for existing items and `GROUP_WIDE` for items that span the group; an explicit scope list on each engagement, with removals kept; copy the scope from the universe item; recording only, no access change). 0458 (entity scoping, server: a company switch, off by default; when on, a person without `AUDIT_CROSS_ENTITY_READ`, `AUDIT_ADMIN` or `AUDIT_HEAD_APPROVE` sees an engagement only if every entity and business unit in its scope list is covered by one of their assignments; applies to the engagement list, every route under an engagement and the dashboard, activity, task, report, quality and follow-up lists, through the same check as engagement scoping). Of the six permissions in the decision only `AUDIT_CROSS_ENTITY_READ` was needed: reading and managing links already use the universe and engagement permissions, and who is assigned to an entity is `ENTITY_MANAGE`; `AUDIT_ENTITY_READ`, `AUDIT_ENTITY_MANAGE`, `AUDIT_ENGAGEMENT_ASSIGN` and `AUDIT_ENGAGEMENT_READ` are left uncreated until something needs them. 0459 (screens for the links and the switch). Still to build, in this order: Internal Audit links (screens for the links; workpaper and finding carrying the same scope); scope-aware audit permissions (`AUDIT_ENTITY_READ`, `AUDIT_ENTITY_MANAGE`, `AUDIT_ENGAGEMENT_ASSIGN`, `AUDIT_ENGAGEMENT_READ`, `AUDIT_ENGAGEMENT_MANAGE`, `AUDIT_CROSS_ENTITY_READ`) so that `AUDIT_READ` never grants every entity; legacy universe records stay explicitly unassigned. `fuel_legal_entities` is not reused yet: it has no country, entity type, parent or dates, so it needs a mapping agreed with the fuel owners first (the new table already has `legacy_source` and `legacy_source_id` for it) |
| G10 | Four-status engagement lifecycle, no approval or conflict declaration | P0 | 01, weakness 8 | 0403 (back end: independence declarations, request and approval to start fieldwork with readiness checks, guarded moves to reporting and closed). Screen: 0404 (a Lifecycle tab on each engagement). 0409: an optional switch (off by default) that blocks workpaper files, sampling plans and findings on an engagement still in planning. 0423: the same switch now also blocks creating a test, recording a test result, raising an exception and submitting the report. Decided not to gate programme apply (building the programme is planning work and a closed engagement already refuses it) or dismissing an exception (it can only clean up something raised during fieldwork). Not yet: declarations by people added later are only checked at the next start request |
| G11 | Plan changes after approval not versioned | P0 | `AnnualAuditPlan` | 0388 (every change recorded with a reason) and 0396 (a full version saved at approval and after each approved change; changes to an approved plan need a second person). Done. Policy choice: a one-person team can approve its own change with a recorded reason |
| G12 | Multi-year strategy, capacity and resource planning | P1 | 0410 (back end: days available per auditor per year, budget days and named allocations per plan entry, over/under view). Screen: 0411 (a capacity panel inside each expanded plan). 0429 (back end: a staffing check comparing the people allocated days with the people assigned to the engagement raised from each plan entry). Screen: 0430 (a Plan against assignments block in the capacity panel). 0445 (back end: a time log per engagement and a planned against worked days view). Screen: 0446 (a Time tab on each engagement and a planned against worked block in the capacity panel). 0447 (back end: a multi-year strategy of up to five years, the areas to cover in each year, approval by the head of audit, and a check of the annual plans against it). Screen: 0448 (a Multi-year strategy panel on the Plans page). Nothing left for this gap | done |
| G13 | Management response workflow, risk acceptance, extension approval | P1 | finding holds a single response text | 0389 (response history and position done); 0390 (extension requests with approval, counted, third one to the head of audit); 0397 (risk acceptance with an expiry and an approver other than the risk owner; alerts to approvers and to requesters for extensions, risk-rating changes, plan changes and acceptances). Escalation of overdue actions was already in place (daily reminders, and escalation to the Head of Internal Audit from the configured day). Done |
| G14 | Repeat-finding detection, root-cause and severity criteria | P1 | server (0406), form (0407) and dashboard panel (0408) done; 0424 (edit an existing finding's category and repeat link from the finding detail); 0440 (the dashboard's repeat count now also includes findings a person linked to an earlier finding) | done |
| G15 | Standards and methodology mapping, versioned methodology | P1 | 0412 (back end: versioned methodology with the company's own standards references, publish freezes a version, engagements follow a version and record done, not applicable or deviation per requirement). Screens: 0413 (a Methodology panel in Audit Settings and a Methodology tab on each engagement). 0421 (an optional switch, off by default, that blocks closing an engagement while any requirement has no recorded outcome; a deviation with a reason counts as recorded). 0422 (checkbox for it in Audit Settings). 0436 (back end: a requirement can point at workpaper files of the engagement). Screen: 0437 (a link control under each requirement on the Methodology tab). 0438 (back end: a requirement can point at programme steps of the engagement; a pointer only, the outcome is still recorded by a person). Screen: 0439 (a link control for programme steps under each requirement). Nothing left for this gap | done |
| G16 | Retention and legal hold on audit records | P1 | none found | 0405 (retention years, legal holds that block deleting workpapers, a register of closed engagements past retention). 0420 (a hold also blocks amending a locked report and removing a workpaper link). 0442 (back end: a recorded request and approval to dispose of an engagement's records once past retention; refused under a legal hold; the software still deletes nothing). Screen: 0443 (a Disposal decisions block in the Retention panel). Nothing left for this gap beyond actually deleting records, which stays outside the software | done |
| G17 | Tiers, usage meters, guided setup | P1 | 0414 (back end: a setup checklist worked out from what exists, four usage meters, optional soft limits that only change how a meter is shown). Screens: 0415 (a setup card on the dashboard, a usage panel in Audit Settings). **Tiers and enforcement are not built: they need a commercial decision on what each tier includes and what happens at a limit** | in progress |
| G18 | Committee portal separate from the auditor workspace | P1 | 0416 (back end: committee meetings, a pack of issued reports, recorded decisions with owners and due dates, all readable with `AUDIT_COMMITTEE_READ` alone). Screen: 0417 (a Committee meetings page). 0425 (back end: a member acknowledges or questions a report in the pack, the head of audit answers). Screen: 0426 (an Acknowledgements and questions block in each open meeting). 0427 (alerts: members told of a new meeting and of reports added to a pack, the head of audit told of a question, the asker told of the answer). 0428 (a reminder three days before a planned meeting). 0434 (back end: minutes of a held meeting, drafted by the head of audit, approved once, then frozen). Screen: 0435 (a Minutes block in each open meeting). Minutes are text, not a file; nothing further planned | done |
| G19 | Data imports, continuous auditing rules, combined assurance, third-party and IT packs | P2 | monitoring alerts exist; 0418 (back end: the company sets the amount threshold, backdated days, duplicate window and look-back, and switches individual rules on or off; manual and scheduled scans use them). Screen: 0419 (a settings panel on the monitoring page). 0431 (back end: rules written by the company from plain conditions over journals or bank payments). Screen: 0432 (a `Show rules of your own` button on the monitoring page). 0433 (a dry run: what a rule would find, with examples, before it is saved). 0450 (back end: a combined assurance map, listing for each audit area who gives assurance across the first, second and third lines and external providers, with flags to look at). Screen: 0451 (a Combined assurance panel under the audit universe). 0452 (programme library: a third parties and suppliers pack of ten checks, and four more IT checks for cloud services, system development, remote work and devices, and data migration; they appear in the programme picker with no screen change). 0453 (back end: CSV import of journals or bank payments from outside the platform, read by the company's own monitoring rules). Screen: 0454 (an Imported data panel on the monitoring page). Nothing left for this gap | done |
| G20 | AI assistance | P3 | none | last |

## Order of work

**Stage A: make what exists trustworthy (the first five patches)**

| Patch | Content | Migration |
|---|---|---|
| 0381 | This documentation set | none |
| 0382 | Preparer, reviewer and signer on a workpaper must be different people, with a recorded exception for one-person teams | none |
| 0383 | SHA-256 of each workpaper file, integrity check, and a log of who viewed or downloaded | V1095 |
| 0384 | Plan approver differs from plan creator; risk overrides recorded in the audit trail and restricted once a plan is approved | none |
| 0385 | First split of `AUDIT_MANAGE` into named permissions, granted to current holders | V1096 |

**Stage B: finish the access model.** Move the remaining endpoints to the split permissions; engagement and entity scoping; retire `AUDIT_MANAGE` for the split areas by hand-run script; role templates. About 4 to 5 patches.

**Stage C: risk, control and planning model.** Hierarchical universe, risk register, control library with owners, risk-to-control mapping, versioned scoring, plan versioning and change history, multi-year strategy, capacity. About 8 to 10 patches.

**Stage D: engagement and remediation.** Twelve-step lifecycle with approvals and conflict declarations, management response workflow, risk acceptance, extension approval, escalation to the head of audit, repeat findings, root-cause taxonomy. About 8 to 10 patches.

**Stage E: governance and commercial.** Standards mapping, methodology versioning, retention and legal hold, move evidence to Documents, committee portal, tiers and usage meters, guided setup. About 8 to 10 patches.

**Stage F: advanced assurance and AI.** Data imports and analytics, continuous auditing, combined assurance, third-party and IT packs, integrations, AI assistance that never approves or closes anything. About 15 to 20 patches.

A "Professional" release is stages A to D plus the committee portal.

## Decisions to lock

These follow the plan's recommendations and are treated as agreed unless you say otherwise.

| Decision | Default |
|---|---|
| Internal Audit and Auditor modules | Separate |
| Risk score | Calculated, with documented auditor override |
| Sampling | Auditor judgement first, statistical later; never labelled representative |
| Workpapers and findings | Private by default |
| External visibility | Closed findings only, explicit grant |
| One-person audit teams | Allowed through a recorded, reasoned exception, never silently |
| Evidence | Moves to the shared Documents store, with Internal Audit owning the metadata |
| AI | Advisory only |

## Open questions for you

1. Who may waive a separation rule for a one-person audit team? The first patches use holders of `AUDIT_ADMIN`. Say if it should be a different permission.
2. Should overriding a risk score always need a second person, or only after the annual plan is approved? Patch 0384 applies it only after approval.
3. Is there live production data in `audit_workpaper_files`? That decides how careful the move to Documents (G6) has to be.
