# External Auditor — changelog

## Patch 0573: an auditor with an existing account can accept a further invite (finding F1)

**What changed**
- New `POST /api/v1/auditor/portal/auth/accept-invite` (signed-in portal user, body `{inviteToken}`). It attaches the invite's access to the signed-in account when the invite was sent to that account's email (compared ignoring capitals and spaces). Refused when the invite is invalid, expired or used, the account is disabled, or the emails differ.
- The accept-invite screen: if registration answers that the account already exists, the screen switches to "sign in and accept"; there is also an "I already have an auditor account" link. Sign-in then accept, then on to the portal.
- Rate limit for the new endpoint: 10 per hour per caller, like the other portal auth endpoints.
- `AuditorPortal.test.tsx` was missing its jsdom marker, so its 6 tests failed with "document is not defined" before this patch; the marker is added and they pass.

**Known limits**
- The email check relies on the email stored on the invite. An auditor invited at one address and signed in as another must be re-invited at the right one.
- A portal account made through another portal (for example an accountant) with the same email can now accept an auditor invite too. That is intended, since the account is shared, but the shared account table is still one list across portals (finding F6).
- No change to registration itself, or to what an auditor sees once access is added.

**Checked**
- `AuditorInviteRulesTest`: 4 pass. Syntax check of the changed Java.
- vitest for the auditor portal: 9 pass (3 new, 6 existing now running); `tsc` reports nothing for auditor files.

**Not run**
- Maven compile, Spring start, the endpoint. Whether the portal token filter authenticates requests on this path (it is under the open `/auth/**` pattern, but the method requires `PORTAL_USER`) was reasoned from the security config, not run; if the endpoint answers 401 for a signed-in auditor, that is the first thing to look at.
- No browser check.

## Patch 0574: a share can be limited to one engagement (finding F2)

**What changed**
- A share of evidence or a control exception can now name an engagement (`engagementId` on `POST /api/v1/auditors/shares`, shown in the share list). A share that names none is shown to every auditor access of the business, exactly as before, so **no existing share changes**.
- An auditor whose access belongs to an engagement sees: shares for that engagement, plus business-wide shares. Shares for another engagement are not shown. Access with no engagement (the older kind) sees only business-wide shares.
- The engagement manifest leaves out shares made for a different engagement.
- Sharing to an unknown engagement of the business is refused (404).
- Migration V1201 adds `audit_shares.engagement_id` (nullable, foreign key to the engagement, re-runnable).

**Known limits**
- **Findings are not covered.** Internal Audit findings still reach auditors through their own sharing columns, business-wide. Scoping them needs a change in Internal Audit and is not done.
- An item has one live share, so it can be for one engagement or for the business, not for two named engagements. To show an item to two engagements, share it business-wide.
- No screen change: the business-side section does not offer an engagement choice when sharing; only the API does.
- Evidence requests and queries were already scoped to the engagement and are unchanged.

**Checked**
- `AuditShareRulesTest`: 3 pass. Two new portal tests (another engagement's share hidden; access without an engagement sees only business-wide shares) written alongside the existing isolation tests; they use Mockito and have not been run here.
- Migration V1201 on a scratch Postgres: runs twice; an existing row keeps no engagement; an unknown engagement id is refused by the foreign key.
- Syntax check: the only message is on `AuditorPortalDataService`'s stream line ("invalid method reference"), which the local checker raises because it does not process Lombok getters; it passed before this change and the same lambda pattern is used elsewhere. A real compile will settle it.

**Not run**
- Maven compile, Spring start, the Mockito tests, the endpoints.

## Patch 0575: the external audit gets its own permissions (finding F3)

**What changed**
- Four new permissions (migration V1202): `EXTERNAL_AUDIT_READ` (see the screens), `EXTERNAL_AUDIT_MANAGE` (answer evidence requests and queries), `EXTERNAL_AUDIT_SHARE` (share and withdraw evidence and exceptions), `EXTERNAL_AUDIT_ENGAGEMENT_MANAGE` (create, change, start, complete, archive engagements). `EXTERNAL_AUDIT_INVITE` stays for invitations.
- **Nobody loses access.** The migration copies today's access: holders of `AUDIT_MANAGE` / `AUDIT_ADMIN` get READ and MANAGE; `AUDIT_ADMIN` and `AUDIT_EXTERNAL_SHARE` holders get SHARE; `EXTERNAL_AUDIT_INVITE` holders get ENGAGEMENT_MANAGE and READ. The endpoints accept the new permission **or** the old one.
- Why now: Internal Audit is retiring `AUDIT_MANAGE` and `AUDIT_ADMIN` from roles (`docs/internalaudit/retire-legacy-permissions.sql`), and its readiness check and test only look at Internal Audit's own endpoints. The external-audit business screens depended on those two permissions alone, so running that script would have removed them without any check noticing. A note was added to the script's header.
- Reading is separate from changing: a user with only `EXTERNAL_AUDIT_READ` can list and open but not answer, share or change engagements.

**Known limits**
- The old permissions are still **accepted**, so Internal Audit management still opens the external-audit screens until the old permissions are removed from roles. Removing the overlap is a later step once you have checked roles.
- No screen change: the business-side section does not hide buttons by permission (the server refuses).
- Role templates were not updated; new businesses made from a template get the new permissions only when added there.
- Engagement actions still do not separate who creates from who completes (maker-checker comes with the firm work).

**Checked**
- `ExternalAuditPermissionsTest` (3 pass): every business-side external-audit endpoint names an `EXTERNAL_AUDIT_` permission, every new name is created by V1202, and the migration copies access from the old permissions. It reads source text, so it keeps guarding new endpoints.
- Migration V1202 on a scratch Postgres with five test roles: runs twice; manage-only role gets MANAGE+READ, admin gets MANAGE+READ+SHARE, invite-only gets ENGAGEMENT_MANAGE+READ, share-only gets SHARE, read-only gets nothing (it had no external-audit access before).

**Not run**
- Maven compile, Spring start, the endpoints with real tokens (that each role can still open the screens it could before).

## Patch 0576: safe reference numbers, and a guard on tenant scope (findings F4, F7)

**What changed**
- **Reference numbers.** Evidence requests (`ER-0005`) and queries/review notes (`Q-0003`, `RN-0002`) were numbered "highest so far + 1". Two people creating at the same moment could both read the same highest number, and one would fail on the unique constraint with a conflict. Creating now takes a short lock per business (held until the transaction ends), so the second waits and takes the next number. Numbers and formats are unchanged.
- **Guard test for tenant scope.** `AuditorRepositoryTenantScopeTest` reads the auditor repositories and fails if any method does not take the business (`tenantId`), except three listed ones that are looked up by something already specific (an invite token, an auditor's own account, comments of a request already found for the business). A new unscoped method fails the build.

**Known limits**
- **This is not an end-to-end cross-tenant test.** I did not add endpoint tests that sign in as a user of another business: the project's integration tests need the full Spring and database set-up, which I cannot run here. The existing service tests already check another engagement's request or query is not found, and the portal tests check another business's records are refused. A real cross-tenant endpoint test should be added where it can be run (the one worth having: staff of business B asking for an evidence request id of business A and getting 404).
- The lock uses Postgres advisory locks; it does nothing on other databases (the project uses Postgres 16).
- Numbering uses a lock only when the lock component is present, so tests that build the services by hand are unchanged and unlocked.

**Checked**
- `AuditorRepositoryTenantScopeTest`: 2 pass, scanning 19 repository methods; a deliberately unscoped method made it fail (then removed).
- The lock statement (`pg_advisory_xact_lock(hashtextextended(...))`) runs inside a transaction on a scratch Postgres.
- Syntax check of the changed Java.

**Not run**
- Maven compile, Spring start, two real simultaneous creates.

## 0577 — Audit Practice: the firm, its staff and its client register (step B)

**What changed**
- **New module `auditpractice`** (off until a business is given it; catalogue price 0, no billing built). A firm is a HandyFlow business, so the firm's own staff are its users.
- **Database (V1203).** Firm profile, offices, staff roles (16 firm roles: owner, administrator, managing partner, quality management partner, engagement partner and manager, supervisor, senior, associate, independent reviewer, technical/IT/tax specialists, data analyst, engagement administrator, read-only inspector), clients, each client's legal entities (company, trust, NPO, partnership, sole proprietor, other, with an optional parent entity for group structure) and contacts (at most one primary). Permissions `AUDITPRACTICE_READ/MANAGE/ADMIN` go to the ADMIN role only.
- **API** under `/api/v1/audit-practice`: firm, offices, members (firm roles), users, clients, entities, contacts. Every query is limited to the firm's business. Reading needs READ; changing clients, entities, contacts and offices needs MANAGE; firm details and staff roles need ADMIN.
- **Screens:** Clients (list, add, open with entities, group parent and contacts) and Firm (details, offices, staff and roles).
- **Rules** kept in a plain class (`AuditPracticeRules`): names, email, role, entity type, currency, and a check that a group structure never loops.

**Known limits**
- Firm roles are labels for now. They do not change what anyone can open; that is still the access role. Role templates for the new permissions are not added, so only ADMIN sees the module.
- No link yet between a client and the business's own HandyFlow account, and existing auditor invitations are not yet "claimed" by a firm. Both need the client business's consent through its access grant and come later.
- Offices and entities cannot be deleted, only switched off; entity details other than the parent cannot be edited on screen yet (the API allows it).
- No client numbers, acceptance, independence or engagements; those are step C.

**Checked**
- `AuditPracticeRulesTest`: 6 pass.
- Front end: 7 tests pass (rules, add client, read-only view, server error message, entity under a parent, staff roles); navigation tests pass; type check clean for the changed files.
- V1203 runs twice on a scratch Postgres; ADMIN gets the 3 permissions, other roles none; constraints fire (duplicate names, second primary contact, bad role/type); the service's list queries run.
- Syntax check of the Java.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest` and `ArchitectureVerificationTest` (the new module's allowed dependencies are `shared` and `billing`).

## 0579 — Audit Practice: engagements, acceptance, team and independence (step C, first part)

**What changed**
- **Engagements** for the firm (`ENG-0001`, numbered per firm under a lock): client, optional entity, type (audit, review, agreed-upon procedures, other assurance), period, status.
- **Lifecycle:** Proposal → Waiting for acceptance decision → Accepted (or Declined) → Planning → Fieldwork → Review → Reporting → Completed → Archived (Review can go back to Fieldwork, Reporting back to Review). Acceptance moves happen only through the acceptance decision, never with the status button.
- **Acceptance with a second person.** The requester answers four questions (integrity, competence, resources, conflicts) and gives a risk rating (a high rating needs a note). A different person, holding a partner, quality management partner or firm owner role, approves or declines. Approval needs every answer to be yes; declining needs a reason.
- **Team.** People already holding a firm role are placed on the engagement. A team place only fits certain firm roles (for example the partner place needs an engagement or managing partner; the quality reviewer place needs an independent reviewer or the quality management partner). Removing a person keeps the record.
- **Independence.** Each team member declares for themselves: independent, or a threat with a description. A threat is resolved by someone else with an approving role: accepted with described safeguards, or the person is removed from the team. **Planning cannot start** until there is a partner and every active team member is cleared; the screen lists what is missing.
- **History.** Every status change is written to an append-only history (the database refuses updates and deletes of it).
- **Screens:** an Engagements tab (list, add, open with acceptance, team, independence, status steps and history).
- **Guard test:** `AuditPracticeTenantScopeTest` fails if a statement in the Audit Practice services is not limited to the firm.

**Known limits**
- **Not yet in this step:** engagement letters, roll-forward from the prior year, time and budget, and the engagement quality review sign-off (planned: C, then G). A quality reviewer can be placed on the team, but nothing requires one; that is the firm's policy.
- Which firm roles may approve is fixed in the code for now, not set per firm.
- A person's firm roles are still labels for who may do what in the app; the screens' change buttons are gated by the Audit Practice permissions, and the approving-role check is made on the server for the acceptance decision and threat resolution only.
- Existing engagements cannot be edited (name, period) after creation, and an accepted engagement cannot be re-opened for acceptance.
- No link to the client business's own HandyFlow account or its auditor grant yet.

**Checked**
- `EngagementRulesTest`: 8 pass; `AuditPracticeTenantScopeTest`: 2 pass (a statement without the firm made it fail, then restored).
- Front end: 10 new tests pass (next steps, team places by role, period check, create, acceptance sent, server refusal shown, planning blockers, independence declare and resolve, read-only view); all Audit Practice and navigation tests pass (61); type check clean for the changed files.
- V1204 runs twice on a scratch Postgres; a period that ends before it starts, a duplicate reference, and any update or delete of the history are refused; the list, number-next, team and independence queries run.
- Syntax check of the Java.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest` and `ArchitectureVerificationTest`; two people creating at once; the state-change and decision paths through the real service (they use the same checked rules and queries).

## 0580 — Audit Practice: engagement letters, time and budget (step C, second part)

**What changed**
- **Engagement letters, versioned.** A letter is drafted in the firm's own wording (nothing is supplied), then **issued by a second person** holding a partner, quality management partner or firm owner role, and later recorded as signed (who signed for the client, the date, and where the signed copy is kept). The engagement must be accepted and still running. **Once issued, the text cannot change** (the database refuses it, and refuses deleting an issued letter); a change is a new version, and issuing it marks the earlier signed one as replaced. Only one letter is open at a time.
- **Time.** People on the engagement team log their own time (date, hours up to two decimals, what was done, billable or not) while the engagement is accepted or running. A day cannot pass 24 hours for a person (checked under a lock so two entries at once cannot both pass), nothing can be dated in the future, and people remove only their own entries.
- **Budget.** Budget hours and an optional fee budget per engagement (amounts are what the firm types in; no rates or prices are built in). The screen shows hours used as a percent of budget and says when over budget, with hours by person.
- **Screens:** "Engagement letter" and "Time and budget" sections on the engagement screen.
- The tenant-scope guard test now also covers the new service.

**Known limits**
- No billing, invoicing, rates or write-offs; this is hours and a budget only. Time cannot be edited, only removed and logged again; approval of timesheets is not built.
- The letter is plain text. No templates, no letterhead or PDF, no e-signature (a signed copy is recorded by reference only). Which approving roles may issue is fixed in the code.
- Time entries are not tied to a phase or task; that comes with the audit programme (step D).
- Roll-forward from the prior year (the last part of step C) is not in this patch.

**Checked**
- `EngagementWorkRulesTest`: 6 pass; `AuditPracticeTenantScopeTest`: 2 pass with the new service included.
- Front end: 7 new tests (hours and budget wording, first draft only once accepted, no letter at proposal stage, issued letter has no edit and can be recorded as signed, refusal reason shown, time logged and budget saved, read-only view); the earlier tests were updated for the new sections; all Audit Practice and navigation tests pass (68); type check clean for the changed files.
- V1205 runs twice on a scratch Postgres: editing or deleting an issued letter is refused, a second open letter is refused, a new draft is allowed once the earlier one is signed, an earlier letter can be marked replaced, hours of 0 or over 24 are refused; the budget upsert, time list, day total and next-version queries run.
- Syntax check of the Java.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest` and `ArchitectureVerificationTest`; the issue and sign paths through the real service.

## 0581 — Audit Practice: roll-forward to the next period (end of step C)

**What changed**
- **Roll forward** a completed or archived engagement into next period's engagement, once per engagement (the database refuses a second one). The new engagement is a new proposal with its own number and a link back to the one it came from.
- **Carried over:** client, entity, type, the team (only people still active in the firm, in the same places), the budget (to be revisited), and the wording of the latest engagement letter **as a new draft** to be reviewed and issued by a second person.
- **Starts fresh, on purpose:** acceptance (a second person decides again), independence declarations (each person declares again), time, signed letters and history. The screen says what was and was not carried over.
- **Period:** suggested as the day after the old period ended to the same month end a year on (28 Feb 2027 becomes 29 Feb 2028 and back); the person can change it. It must start after the old period ended.
- **Name:** the screen suggests the old name with each four-digit year moved up one (for example "FY2025 audit" becomes "FY2026 audit").

**Known limits**
- Request lists, workpaper templates and the audit programme are not carried over because they do not exist yet (steps D and E will add them to the roll-forward).
- The roll-forward cannot be undone; an unwanted new proposal stays on the list (there is no delete for engagements).
- Which prior-year balances, risk assessments or findings carry over is not decided; nothing of that kind exists yet.

**Checked**
- `RollForwardRulesTest`: 3 pass; `AuditPracticeTenantScopeTest`: 2 pass with the new service included.
- Front end: 4 new tests (name and period suggestions including leap years, offered only for a finished engagement and sends the suggested period, hidden while running and for readers, server refusal shown). One test caught a real bug in the name suggestion (`FY2025` was not bumped); fixed. All Audit Practice and navigation tests pass (72); type check clean for the changed files.
- V1206 runs twice on a scratch Postgres; the copy statements run: an inactive member is not copied, the budget and the latest letter's wording (as a draft) are, and a second roll-forward of the same engagement is refused.
- Syntax check of the Java.

**Not run**
- Maven compile, Spring start, the endpoint, `PermissionConsistencyTest` and `ArchitectureVerificationTest`; the roll-forward through the real service.

## 0582 — Audit Practice: methodology library

**What changed**
- A firm keeps its own audit programmes and workpaper templates in versions (Methodology section). A programme is a list of procedures (title, objective, assertion, test type); a workpaper template is text.
- A new version starts as a draft copied from the latest one. A draft is edited, then published by a second person with an approving role; the previous published version is marked replaced. A published version and its procedures cannot be changed (database trigger).
- `V1207` adds `ap_method_templates`, `ap_method_versions`, `ap_method_procedures`; endpoints under `/api/v1/audit-practice/methodology`.
- `MethodologyService` is added to the tenant-scope guard test.

**Known limits**
- No content is supplied: the firm writes its own programmes and templates.
- A procedure cannot be edited or reordered once added; remove it and add it again.
- Not yet used by engagements (next patches: programme instantiated into an engagement).

**Checked**
- `MethodologyRulesTest` (6) and the tenant-scope guard (2) pass.
- V1207 runs twice on scratch Postgres; triggers and constraints refuse changes to published versions, a second draft and a bad assertion; the list, new-version copy and retire-then-publish statements run.
- Front end: 7 new tests; 79 pass across Audit Practice and navigation; `tsc` shows no Audit Practice errors.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest` and `ArchitectureVerificationTest`.

## 0583 — Audit Practice: materiality and risk assessment

**What changed**
- Materiality per engagement: benchmark, amount and three percentages entered by the firm (nothing is suggested), with overall, performance and clearly-trivial amounts computed to the cent. A change is a new version; the latest is in force. A second person with an approving role approves a version. A recorded version cannot be edited or deleted (database trigger; only the approval fills in, once).
- Risk register per engagement: area, optional assertion, inherent and control rating, suggested rating (the higher of the two), final rating, significant-risk and fraud-risk flags, planned response. A final rating that differs from the suggested one needs a recorded reason (service and database check). Every add, change and removal is written to an append-only history.
- Both are changeable only while the engagement is in planning, fieldwork or review.
- `V1208`; endpoints under `/api/v1/audit-practice/engagements/{id}/materiality` and `/risks` (+ `/risks/history`); `PlanningService` added to the tenant-scope guard; two sections on the engagement screen.

**Known limits**
- "Higher of the two" is a plain labelling rule, not a standards matrix; the firm's own rating scheme and the percentages are its own to set and confirm.
- The risk history has an endpoint but no screen yet. Risks are not yet linked to programme procedures (next).

**Checked**
- `PlanningRulesTest` (6) and the scope guard (2) pass.
- V1208 runs twice on scratch Postgres; triggers refuse changing, re-approving or deleting a materiality version and changing the history; the override check and bad assertion are refused; the history insert and list ordering run.
- Front end: 9 new tests; 88 pass across Audit Practice and navigation; `tsc` clean for Audit Practice.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`.

## 0584 — Audit Practice: audit programme in the engagement

**What changed**
- A published programme template is added to an engagement as a snapshot (title, objective, assertion, test type of each procedure as published). Later template versions do not change it. A given template version can be added once per engagement.
- Each step has a status (not started, in progress, done, not applicable), a conclusion (required for done), a reason (required for not applicable), an optional linked risk and an optional assignee from the engagement team. Done records who and when.
- The engagement screen shows progress per programme and lists high-rated or significant risks that no step is linked to.
- A programme can be removed only while no step has been worked on. Changes only while the engagement is in planning, fieldwork or review.
- `V1209`; endpoints under `/api/v1/audit-practice/engagements/{id}/programmes`; `ProgrammeService` added to the tenant-scope guard.

**Known limits**
- No ad hoc steps (only those from the template), no reordering, and no assignee control on the screen yet (the endpoint accepts it).
- "Uncovered" is a prompt, not a gate: planning can still start and the engagement can still move on.
- Done is a status, not a review sign-off; reviewer sign-off arrives with workpapers.

**Checked**
- `ProgrammeRulesTest` (2) and the scope guard (2) pass.
- V1207–V1209 run on scratch Postgres (twice for each); the copy of procedures, the duplicate refusal, the uncovered-risk query, the done/not-applicable checks, unlinking when a risk is deleted, and the "worked on" guard query run.
- Front end: 7 new tests; 94 pass across Audit Practice and navigation; `tsc` clean for Audit Practice.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`.

## 0585 — Audit Practice: account map

**What changed**
- Each engagement has a list of the client's accounts (code, name) mapped to the financial statement line they belong to, with an in-scope flag (a reason is required when out of scope) and an optional link to a risk.
- Accounts can be added one at a time or pasted as lines of `code, name, statement line` (tab or comma). A header line is skipped; codes already on the engagement (case-insensitive) are skipped and counted; lines that cannot be read are listed, not guessed.
- The screen groups accounts by statement line with counts of accounts and accounts in scope.
- Changes only while the engagement is in planning, fieldwork or review.
- `V1210`; endpoints under `/api/v1/audit-practice/engagements/{id}/accounts` (+ `/import`); `AccountMapService` added to the tenant-scope guard.

**Known limits**
- No balances: those come with trial balance snapshots (step F). Mapping is not yet used for lead schedules or risk coverage.
- The statement lines are free text the firm chooses, not a supplied list.
- No file upload of a chart of accounts yet, only pasted text.

**Checked**
- `AccountMapRulesTest` (4) and the scope guard (2) pass.
- V1210 runs twice on scratch Postgres; the skip-existing insert (case-insensitive), the plain duplicate refusal, the out-of-scope check, the grouped overview and unlinking when a risk is deleted run.
- Front end: 7 new tests; 101 pass across Audit Practice and navigation; `tsc` clean for Audit Practice.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`.

## 0586 — Audit Practice: client request list (PBC) and evidence index

**What changed**
- The firm keeps its own request list per engagement: numbered `PBC-001…` per engagement, with title, optional description, statement line, who it was requested from and a due date. Status moves requested → received → accepted / returned, or not available; a not-available request can be asked for again, an accepted one reopened by returning it. Accepting needs evidence recorded; returning or not available needs the reason. Every move is kept in an append-only history. Past-due requests still with the client show as overdue.
- An evidence index records what was received or obtained (source: client, firm or third party; file name, where it is kept, or a description; date received), optionally against a request or a programme step. Evidence behind an accepted request cannot be removed until the request is returned.
- Requests are never deleted (the history is append-only); withdraw by marking not available with a reason.
- Changes only while the engagement is accepted and running (accepted to reporting).
- `V1211`; endpoints under `/api/v1/audit-practice/engagements/{id}/pbc`; `PbcService` added to the tenant-scope guard.

**Known limits**
- This is the firm's own list. It is not connected to the client business's evidence-request module or the portal, because a firm client is not yet linked to a business account (needs the client's consent through an access grant). Nothing is sent to the client.
- The index holds metadata only: no file upload, hashing or virus scan here. Linking to the shared evidence module comes with that client link.
- Request history has an endpoint but no screen; the latest note shows on the request.
- Programme steps can be linked in the API (`stepId`) but the screen only links evidence to requests.

**Checked**
- `PbcRulesTest` (6) and the scope guard (2) pass.
- V1211 runs twice on scratch Postgres; numbering, duplicate refusal, the append-only history, the latest-note subquery, the evidence checks (needs a locator, source list) and the evidence-to-request status lookup run.
- Front end: 8 new tests; 109 pass across Audit Practice and navigation; `tsc` clean for Audit Practice.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`.

## 0587 — Audit Practice: workpapers and review notes (and a fix to 0584)

**What changed**
- Workpapers per engagement, numbered `WP-001…`, started blank or from the published version of a workpaper template (text copied as it was). Optional link to a programme step and a statement line.
- Lifecycle: draft → prepared → reviewed → locked. Anyone on the engagement team prepares (text required). A different person with a reviewing team role (partner, manager, supervisor, senior, quality reviewer; an associate prepares but does not review) signs off the review and later locks. Returning a workpaper to the preparer needs the reason, clears the sign-offs and records the reason as a review note. A locked workpaper cannot be changed or deleted (database trigger); the content of a prepared or reviewed one is fixed until it is returned.
- Review notes: a reviewer raises a note on a prepared or reviewed workpaper; a team member answers it; only the person who raised it clears it. Reviewing needs no open notes; locking needs every note cleared. Notes cannot be rewritten or deleted (trigger).
- Changes only while the engagement is in planning, fieldwork, review or reporting.
- `V1212`; endpoints under `/api/v1/audit-practice/engagements/{id}/workpapers`; `WorkpaperService` added to the tenant-scope guard.
- **Fix (0584):** the programme step assignee check queried `ap_engagement_team.user_id`, a column that does not exist (the team table holds `member_id`). It now joins `ap_members`. My earlier scratch test used a stand-in table with the wrong column, so it did not catch this.

**Known limits**
- Which team roles may review is a workflow choice made here, not a standards rule and not yet configurable per firm.
- A locked workpaper cannot be reopened; a correction is a new workpaper. A reopen with a recorded reason can be added if you want it.
- No tick marks, cross-references or file attachments yet; text only. Evidence index entries are not shown inside the workpaper.
- A user who holds two firm roles is treated as their highest reviewing team role.

**Checked**
- `WorkpaperRulesTest` (7) and the scope guard (2) pass.
- V1212 runs twice on scratch Postgres using the same column layout as the real team and member tables; triggers refuse editing a signed-off workpaper, deleting it, changing it once locked, rewriting or deleting a note, and an answer with no response. The team-role lookup, the list with open-note counts and the return-to-draft path run.
- Front end: 8 new tests; 117 pass across Audit Practice and navigation; `tsc` clean for Audit Practice.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`.

## 0588 — Audit Practice: external confirmations register

**What changed**
- A register of external confirmations per engagement, numbered `CONF-001…`: type (bank, debtor, creditor, legal, other), who is asked, optional account reference, currency and amount per the books; optional link to a programme step and a workpaper (API).
- Status: not sent → sent (date, reply-by date, and a recorded yes/no for "sent by the firm directly") → replied (date, amount confirmed, a yes/no for "reply came directly to the firm") or no reply (alternative procedures required), or cancelled (reason required). A late reply can still be recorded after no reply.
- The difference between the books and the reply is computed; a reply that differs needs its explanation (service and, for the other cases, database checks). Sent requests past their reply-by date show as overdue. The screen summarises outstanding, overdue, replied and with-difference.
- Changes only while the engagement is in planning, fieldwork, review or reporting. Only a draft can be edited.
- `V1213`; endpoints under `/api/v1/audit-practice/engagements/{id}/confirmations`; `ConfirmationService` added to the tenant-scope guard.

**Known limits**
- A register only: nothing is sent to a third party and no letter is generated. The "sent directly" and "reply direct" boxes record what the firm says happened; they are not verified.
- No history table of status moves (dates and who sent are stored on the row); a replied confirmation cannot be edited, only noted in the workpaper.
- Tick marks and tie-out are not built yet; they need the trial balance and ledger snapshots (step F) to be worth having.

**Checked**
- `ConfirmationRulesTest` (5) and the scope guard (2) pass.
- V1213 runs twice on scratch Postgres; the constraints refuse sent without a date, replied without a date, no reply without alternative procedures, cancelled without a reason and a duplicate number; the difference arithmetic runs.
- Front end: 7 new tests; 124 pass across Audit Practice and navigation; `tsc` clean for Audit Practice.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`.

## 0589 — One External Audit module (merges Audit Practice into it)

**What changed**
- Audit Practice was a separate module (`auditpractice`) with no dashboard tile and no `tenant_modules` rows, so nobody could reach it. It is now part of **External Audit** (`externalaudit`), which already has the dashboard tile.
- One page at `/external-audit/:section` with one section menu in two groups: **Your auditors** (the business side: auditor access, evidence requests, queries, audit pack; shown to everyone with the module) and **Audit firm** (Engagements, Clients, Methodology, Firm; shown only with `AUDITPRACTICE_READ`).
- `/audit-practice` and `/audit-practice/<section>` redirect to the same section under `/external-audit`, so old links and bookmarks work.
- The separate Audit Practice entry is removed from the module list; the External Audit dashboard tile text now mentions the firm side.
- Back end: all Audit Practice endpoints check the `externalaudit` module. `V1214` moves the three `AUDITPRACTICE_*` permissions to module `externalaudit`, carries any `auditpractice` tenant module rows over to `externalaudit`, gives a business that already started a firm profile the module (a 60-day trial, as V1059 did), deletes the old rows and switches the old catalogue entry off. Price stays 0.

**Known limits**
- A business with External Audit now has the firm side available too. What its users see is decided by the permissions: only the ADMIN role has `AUDITPRACTICE_*` today, so every business admin sees the firm group. If that is not wanted, the permissions should not be given to ADMIN by default; say so and I will change it.
- The old catalogue row is switched off, not deleted, so existing references stay valid.
- Whether anything else in the system lists modules by the key `auditpractice` (reports, billing or admin screens) has not been checked beyond the code searched.

**Checked**
- Front end: 6 new tests for the merged page (menu per permission, default section, firm sections open and are refused without the permission, old links redirect); Audit Practice, External Audit and navigation tests pass (130); `tsc` clean for the files changed.
- V1214 runs twice on a scratch Postgres with stand-in tables: permissions re-keyed, tenant rows moved (one tenant with both rows ends with one; one with only the old key gets the new; a tenant with a firm profile gets a trial), old catalogue entry off.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`, and V1214 against the real schema.

## 0590 — Judgmental samples

**What changed**
- Each engagement can hold samples (SAMP-001, …): a title, the population it is drawn from (description, optional item count and value), the reason the items were chosen, and an optional link to a programme step or workpaper.
- Items are pasted as lines of "reference, description, amount". References already in the sample are skipped and counted; lines that cannot be read are listed. Each item is tested one by one: no exception, or an exception that must carry a note.
- The sample shows items tested, exceptions, the exception rate of items tested, the value selected and its share of the population value.
- Completing a sample needs at least one item, every item tested and a conclusion. A completed sample and its items cannot be changed (database trigger), and a sample can never be deleted. A tested item cannot be removed.
- Back end: `V1215`, `SampleRules/Service/Controller` under `/engagements/{id}/samples`. Front end: `SampleSection` on the engagement.

**Known limits**
- Judgmental only. No random or statistical selection yet, and the figures make no statistical claim about the population.
- Items are tested on screen one by one; they are not yet linked to evidence or to tick marks.
- Samples are not yet linked to misstatements; an exception is a note only.

**Checked**
- Rules tests (5), the tenant-scope guard (now includes SampleService), front end: 7 new tests; Audit Practice and External Audit suites (93) and `tsc` pass.
- V1215 runs twice on a scratch Postgres: first insert into an empty sample, case-insensitive duplicate skipped, exception without a note refused, completion without a conclusion refused, and after completion the sample, its items and any delete are refused.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`, and V1215 against the real schema.

## 0591 — Random and systematic selection

**What changed**
- A sample can now be selected from a pasted population: random (without replacement) or systematic (every k-th item from a random start). The firm gives the size and may give a seed; if none is given one is drawn. The seed, the method and a SHA-256 fingerprint of the population's references are kept with the sample.
- The population is put in a fixed order before selecting, so the same population, method, size and seed always give the same items, however the list was pasted. Duplicate references and unreadable lines stop the selection. Up to 50 000 population lines and 2 000 sampled items.
- Only the sample is stored, not the whole population. The population count and value (when every line has an amount) are set from what was pasted.
- Back end: `V1216` (three columns on `ap_samples`; existing samples stay judgmental), `POST /engagements/{id}/samples/select`. Front end: a "Select at random or systematically" panel.

**Known limits**
- The tool does not work out sample sizes, intervals for a confidence level, or evaluate results statistically; the firm decides the size and what an exception means. No claim of conformity with any sampling standard is made.
- The seed can be repeated only with the same population, which the fingerprint helps to show; the population itself is not kept.
- Stratification and monetary-unit sampling are not built.

**Checked**
- Rules tests (8): same seed gives same items regardless of paste order, different seed differs, systematic spacing, request checks. Scope guard, 95 front-end tests and `tsc` pass.
- V1216 on a scratch Postgres on top of V1215, run twice: existing sample stays judgmental, a RANDOM sample with a seed is accepted, an unknown method is refused, and updates still work.

**Not run**
- Maven compile, Spring start, the select endpoint, `PermissionConsistencyTest`, `ArchitectureVerificationTest`, and V1216 against the real schema.

## 0592 — Trial balance snapshots and lead schedule

**What changed**
- Each engagement can import trial balances: pasted lines of "code, name, debit, credit" (tab or comma), labelled, marked current or prior year, with the period end and where it came from. Each import is a snapshot (TB-001, …) that is never edited or deleted (database trigger); a corrected trial balance is a new snapshot.
- Any unreadable line, repeated account code or non-numeric amount stops the import and is listed, because a trial balance has to be whole. A trial balance that does not balance is saved and flagged with the difference, not refused.
- The lead schedule takes the latest current and latest prior snapshot and groups the balances by the statement lines of the account map: accounts, current, prior, change and change %. It lists mapped accounts missing from the trial balance, and trial balance accounts that are not in the account map. Debits are positive, credits negative.
- This is not a general ledger: only imported snapshots are held.
- Back end: `V1217` (`ap_tb_snapshots`, `ap_tb_lines`), `TrialBalanceRules/Service/Controller` under `/engagements/{id}/trial-balances` and `/lead-schedule`. Front end: `TrialBalanceSection` and `LeadScheduleSection` on the engagement.

**Known limits**
- Names containing commas must be pasted tab-separated. Only a "debit, credit" layout is read; a single signed balance column is not.
- No comparison of two snapshots of the same year, no adjusting journals, no link from a lead schedule line to workpapers or materiality yet.
- Accounting-package file imports (Xero, Sage, etc.) are not built; the firm pastes an export.

**Checked**
- Rules tests (5), the tenant-scope guard (now includes TrialBalanceService), 101 front-end tests and `tsc`.
- V1217 on a scratch Postgres, run twice: totals and the debit minus credit query, duplicate code refused, bad year refused, update and delete of snapshots and lines refused.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`, and V1217 against the real schema.

## 0593 — Flux review

**What changed**
- Each engagement has a flux review on top of the lead schedule. The firm sets its own thresholds, an amount, a percentage, or both. A line is flagged when it moves by at least either one. With no thresholds set, nothing is flagged and no default is assumed.
- Flagged lines need an explanation. An explanation is never edited or deleted (database trigger): a new one is added and the earlier ones stay in a history. The screen shows how many lines are flagged and how many have no explanation yet.
- Back end: `V1218` (`ap_flux_settings`, `ap_flux_explanations`), `FluxRules/Service/Controller` under `/engagements/{id}/flux` (GET, `/history`, PUT `/settings`, POST `/explanations`). Front end: `FluxSection` on the engagement.

**Known limits**
- It reviews statement-line totals only, not individual accounts. Explanations are free text; they are not linked to evidence or workpapers, and an unexplained flagged line does not yet block anything (for example completing the engagement).
- Thresholds are not tied to materiality; the firm types them.

**Checked**
- Rules tests (3), the tenant-scope guard (now includes FluxService), 107 front-end tests and `tsc`.
- V1218 on a scratch Postgres, run twice: the settings upsert (second save replaces the first), blank explanation refused, negative threshold refused, update and delete of an explanation refused.

**Not run**
- Maven compile, Spring start, the endpoints, `PermissionConsistencyTest`, `ArchitectureVerificationTest`, and V1218 against the real schema.

## 0594 — Journal entry testing

**What changed**
- Each engagement can import the client's journal listing (JE-001, …): pasted lines of "entry no, date, account, description, debit, credit, posted by". A listing is never edited or deleted (database trigger); a corrected one is a new listing. Any unreadable line stops the import and is listed. It shows entries, lines, the date range and how many entries do not balance.
- The firm picks its own criteria and runs them: posted on a weekend, round amounts (a multiple the firm types), an amount of at least a given figure, a date range, no description, posted by a named person, posted to an account, and entries whose debits do not equal credits. Entries can be required to meet any criterion or all of them. Running only reads; it stores nothing.
- The entries found can be made into a judgmental sample (existing samples feature), with the criteria written into the sample's basis, so each entry is tested and concluded on like any other sample. Up to 2 000 entries; more must be narrowed.
- Back end: `V1219` (`ap_journal_imports`, `ap_journal_lines`), `JournalRules/Service/Controller` under `/engagements/{id}/journals` (list, import, `/{jid}/run`, `/{jid}/to-sample`). Front end: `JournalSection` on the engagement.

**Known limits**
- The criteria only choose entries to look at. They are not a standard, none is applied by default, and a match says nothing about whether an entry is wrong. No claim of conformity with any standard is made.
- Descriptions with commas need tab-separated pasting. Only the layout above is read; no accounting-package file imports.
- Listings are not tied to a trial balance snapshot, and totals are not reconciled to one. Up to 100 000 lines per listing; the matching is done in memory.
- Individual lines of an entry are not shown on screen.

**Checked**
- Rules tests (5), the tenant-scope guard (now includes JournalService), 112 front-end tests and `tsc`.
- V1219 on a scratch Postgres, run twice: entries counted case-insensitively, the unbalanced-entry query, negative amount refused, update and delete of a listing refused.

**Not run**
- Maven compile, Spring start, the endpoints (including the sample made from entries, which calls the existing sample service), `PermissionConsistencyTest`, `ArchitectureVerificationTest`, and V1219 against the real schema.

## 0595 — Fix: start-up failed on a duplicate bean name

**What was wrong**
- The application did not start. Both the accountant module and Audit Practice have a class called `EngagementService`, and Spring names both beans `engagementService`. It reported a conflicting bean definition. (Found when you ran it: the code compiled, so this was the first start-up problem.)

**What changed**
- The Audit Practice one is now named `auditPracticeEngagementService`. Nothing refers to it by name, only by type, so no other code changes.
- A new test, `BeanNamesAreUniqueTest`, scans every Spring component in the platform and fails if two share a bean name. Checked here: it fails on the original clash and passes with the fix. It found no other clashes.
- Also checked: no two Audit Practice endpoints share a method and path (108 mappings).

**Not run**
- Spring start itself, so there may be further start-up problems (the new migrations V1204–V1219 run for the first time when it starts).

## 0596 — Fix: the old Audit Practice module was still offered

**What was wrong**
- First real start-up (your log): all 19 migrations (1201–1219) applied cleanly and the app started. But at 19:40:55 the module `auditpractice` was activated for your tenant, although 0589 (V1214) was meant to retire it.
- Cause: V1214 switched the old catalogue row off with the column `is_active`. The tenant catalogue reads the other column, `active` (the original column; `is_active` was added later for admin screens). So the old module was still listed and could be switched on. A tenant that does so gets a module row that nothing uses, so External Audit and its "Audit firm" group would not appear for it.

**What changed**
- `V1220` switches the old row off on both columns, and moves any tenant that switched the old module on since V1214 over to External Audit (same status and trial end), then removes the old tenant rows. Re-runnable. Checked on a scratch Postgres run twice: the old row is off on both columns, a tenant with only the old module gets External Audit, and a tenant that already had External Audit keeps its row.

**Not changed (platform code, not Audit Practice)**
- `ModuleService.activateModule` looks the module up by key without checking it is active, so any retired module can still be switched on by a direct call. Worth a guard, but it is shared billing code, so I left it for you to decide.

**Seen in the log, not caused by this work**
- The `ClientAbortException` errors are the browser dropping connections while the dashboard loaded. The entitlement and token-version reports are the platform's report-only modes (`token=2 current=3`): sign out and in again to refresh the token's permissions.

**Not run**
- The Audit Practice endpoints and screens against the running app.

## 0597 — Misstatement register

- `V1221`: `ap_misstatements` (kind FACTUAL/JUDGMENTAL/PROJECTED, signed effects on profit and net assets, optional sample link, status IDENTIFIED/ADJUSTED/UNADJUSTED) and an append-only `ap_misstatement_history`. A resolved item must carry management's response. Misstatements cannot be deleted.
- `MisstatementRules`, `MisstatementService`, `MisstatementController` under `/engagements/{id}/misstatements` (list, history, create, edit while unresolved, resolve, reopen with reason). Every change writes a history row.
- Summary sums only items left uncorrected: net and gross per measure, the larger gross total as the aggregate, set beside the latest approved materiality (overall, performance, clearly trivial). Figures only; no conclusion text.
- Front end: `EngagementMisstatements.tsx`, wired after samples. Open only on PLANNING, FIELDWORK, REVIEW and REPORTING engagements for users who can manage.
- Limits: no standards claim; no automatic link to the trial balance or lead schedule; no link to individual sample items; resolved items change only by reopening (history kept).

## 0598 — Management representation letters

- `V1222`: `ap_representations` (versions; DRAFT, REQUESTED, RECEIVED, DECLINED, SUPERSEDED). One letter in progress per engagement. A trigger fixes the text once it is marked as sent, fixes management's answer once recorded, and blocks deletion of anything but a draft. A signature needs a signer and a date; a refusal needs what management said.
- `RepresentationRules`, `RepresentationService`, `RepresentationController` under `/engagements/{id}/representations`: draft, edit, remove (drafts), mark sent (dated), record signed, record declined. A later version supersedes an earlier answered one when it is sent.
- Front end: `EngagementRepresentations.tsx`, wired after misstatements; changes only on open engagements for users who can manage.
- Limits: the firm writes all wording (no template or standard text is supplied); no standards claim; no check of the signing date against any report date; no file upload of the signed copy (the reference field points to where it is kept).

## 0599 — Going-concern and subsequent-events checklists

- `V1223`: `ap_check_items` (two lists, numbered GC-nn and SE-nn, optional date, status OPEN/DONE/NOT_NEEDED) and an append-only `ap_check_history`. Answering an item needs a note; items cannot be deleted.
- `ChecklistRules`, `ChecklistService`, `ChecklistController` under `/engagements/{id}/checklists` (list, history, add, edit while open, resolve, reopen with reason).
- Front end: `EngagementChecklists.tsx`, wired after representation letters, with a count of items still open per list.
- Limits: the firm writes every item (none supplied); no standards claim; nothing concludes on going concern or subsequent events; no link to misstatements, journals or the trial balance.

## 0600 — Engagement quality review

- `V1224`: `ap_eqr_points` (raised, answered, cleared; text never rewritten or deleted) and `ap_eqr_signoffs` (one fixed record per engagement). After sign-off no point can be raised or changed.
- `QualityReviewRules`, `QualityReviewService`, `QualityReviewController` under `/engagements/{id}/quality-review`. The reviewer is the engagement's active QUALITY_REVIEWER team member (a person has one team role per engagement, so the reviewer is not also on the team). Only the reviewer raises, clears, sends back and signs; the team answers; sign-off needs every point cleared and a note of what was reviewed.
- Front end: `EngagementQualityReview.tsx`, wired after the checklists. It tells the user if no reviewer is on the team.
- Limits: the system does not decide whether a review is required for an engagement; no standards claim; no link to the review of individual workpapers; no tie to report approval yet.

## 0601 — Report approval

- `V1225`: `ap_reports` (versions; DRAFT, APPROVED, ISSUED, SUPERSEDED). A database check requires a report date and an approver other than the drafter once approved, and an issue date once issued. A trigger fixes approved text, report date and approver (withdrawing the approval returns it to draft), fixes issued reports, and blocks deleting anything but a draft. One report in progress at a time.
- `ReportRules`, `ReportService`, `ReportController` under `/engagements/{id}/reports`: draft, edit, remove (drafts), approve (a PARTNER on the team, not the drafter, with the report date), withdraw (reason), issue (dated, not in the future, not before the report date). Issuing replaces the earlier issued version.
- The overview also returns plain counts from elsewhere on the file (workpapers not locked, review notes not cleared, misstatements unresolved and uncorrected, checklist items open, quality review state, representation letter state). They inform; nothing is blocked by them.
- Front end: `EngagementReport.tsx`, wired after the quality review.
- Limits: the firm writes all wording (none supplied); no standards claim; no opinion wording or report type logic; no tie to the quality review sign-off, representation letter or misstatement totals as a gate.

## 0602 — File assembly record and retention date

- `V1226`: `ap_file_assembly` (one fixed record per engagement: assembly date, the retention date the firm chooses, a note on what was assembled and where it is kept) and an append-only `ap_file_assembly_history`. A trigger blocks deleting or rewriting the record; the retention date can only move later.
- `FileAssemblyRules`, `FileAssemblyService`, `FileAssemblyController` under `/engagements/{id}/file-assembly` (overview, record, extend with a reason). Recording needs a COMPLETED or ARCHIVED engagement and a PARTNER or MANAGER on the team.
- Front end: `EngagementFileAssembly.tsx`, wired after the report, with plain counts of locked workpapers and the issued report date.
- Limits: a record only. It does not archive, move, delete or block anything, and engagement status changes are unchanged. No retention period is suggested; the firm chooses it. No standards claim. Enforcing retention (blocking removal of files before the date) is not built.

## 0603 — Fix: bean names of the report classes

- Patch 0601 added `ReportService` and `ReportController` in the audit practice package. The HR module already has classes with those names, so Spring would have refused to start with "conflicting bean definition", as happened with `engagementService` before 0595. My bean-name test (added in 0595) caught it when I ran it for the next patch; I should have run it for 0601.
- Both now carry explicit bean names (`auditPracticeReportService`, `auditPracticeReportController`). No behaviour change.

## 0604 — Firm quality management register

- `V1227`: firm-level `ap_qm_risks` (area labels only), `ap_qm_responses`, `ap_qm_checks` (monitoring checks, append-only), `ap_qm_deficiencies` and an append-only `ap_qm_history`. Nothing is deleted: risks and responses are retired with a reason; a deficiency moves OPEN, REMEDIATING (plan needed), CLOSED (closing note needed, closed by someone other than who raised it) and is then fixed. A check with issues noted needs a note.
- `QualityManagementRules`, `QualityManagementService`, `QualityManagementController` under `/api/v1/audit-practice/quality`.
- Front end: a new "Quality" section in the Audit firm menu (`QualityTab.tsx`), with the last 50 changes listed.
- Limits: the firm writes everything; area names are labels, no claim of conformity with any standard; no scheduling or reminders for checks; deficiencies can link to a risk or response in the API but the screen does not offer the link yet; not tied to engagements or to the quality review.

## 0605 — Inspection summary

- Read-only; no migration. `InspectionService` and `InspectionController` at `GET /api/v1/audit-practice/inspection` (any firm read permission, so a read-only inspector role can use it) gather, per engagement: workpapers locked of total, review notes not cleared, misstatements not resolved and left uncorrected, open checklist items, quality review signed off, latest representation letter state, report issue date, file assembly date and retention date. For the firm: active risks and responses, how many have no response or no check, the latest check date, deficiencies open and closed.
- Front end: an "Inspection summary" section in the Audit firm menu, with a CSV download of the engagement lines.
- Both classes carry explicit bean names (`auditPracticeInspectionService`, `auditPracticeInspectionController`): the fleet module already has classes of those names. I ran the bean-name test before delivery this time.
- Limits: counts only, nothing scored, no standards claim; no per-engagement drill-down links; no PDF; no external sharing with an inspector outside the firm's own users.

## 0606 — Group audit: components

- `V1228`: `ap_group_components` (a component is one of the firm's own engagements or an outside component auditor; scope labels; optional component materiality; the firm's written instruction and the response) and an append-only `ap_group_component_history`. Database checks: an internal component links to another engagement, never the group itself, and only once while active; an external one names the auditor; a response needs an instruction first, a note, and a date not before the instruction; a withdrawal needs a reason. A trigger fixes the instruction, scope and component once instructed, fixes the response once recorded, and blocks deletes.
- `GroupComponentRules`, `GroupComponentService`, `GroupComponentController` under `/engagements/{id}/components`: add, edit (until instructed), instruct, record response, withdraw. The overview shows, for an internal component, the linked engagement's status and issued report date, and the group's approved overall materiality.
- Front end: `EngagementComponents.tsx` on the engagement, before the file assembly section.
- Limits: the firm writes every instruction (none supplied); no standards claim; component materiality is the firm's own figure compared by figures only; no sharing with the outside auditor (no portal for component auditors); no consolidation or group financial statements; a component's workpapers and misstatements are not pulled into the group file.

## 0607 — Firm transparency report

- `V1229`: `ap_transparency_reports` (firm-level; versions; DRAFT, APPROVED, PUBLISHED, SUPERSEDED). Approved needs the firm's figures captured and an approver other than the drafter; published needs a date. A trigger fixes approved and published text, period and figures (withdrawing approval returns it to a draft and clears the figures), and blocks deleting anything but a draft. One report in progress at a time.
- `TransparencyRules`, `TransparencyService`, `TransparencyController` under `/api/v1/audit-practice/transparency`. Approval needs a firm role of FIRM_OWNER, MANAGING_PARTNER or QUALITY_MANAGEMENT_PARTNER (a workflow choice, not a legal one). Approving captures, as JSON stored with the report: engagements by status, reports issued, engagements with the quality review signed off, and the quality management counts from the inspection summary.
- Front end: `TransparencyReport.tsx`, at the bottom of the Quality section.
- Limits: the firm writes all wording (none supplied) and decides whether it must publish one (the system does not say); no standards or legal claim; the figures are counts from this system only (no fees, staff or client numbers); publishing records a date, it does not put the report on any website.
- Bean names are explicit (`auditPracticeTransparencyService`, `auditPracticeTransparencyController`) as a precaution; the bean-name test passes.

## 0608 — Monetary-unit sample selection

- `V1230`: the sample selection method list gains `MONETARY_UNIT` (the column is widened to fit the name). Existing samples are untouched.
- `SampleRules`: monetary-unit selection takes every interval-th currency unit (population value divided by the sample size) from a random start drawn from the seed, and selects the item holding each unit. Items at least as large as the interval are always selected; an item hit twice is listed once, so fewer items than the size can result. Needs an amount above nil on every line. Same population, size and seed give the same items. The basis text records the method and the seed.
- `SampleService.select` rejects a monetary-unit population with missing, zero or negative amounts, with a message naming the line.
- Front end: a "Monetary unit" option in the selection form with a plain note on the above.
- Limits: this selects items; it makes no statistical claim (no confidence level, no projection of errors to the population, no sample-size calculation). Zero and negative items must be tested separately by the firm.

## 0609 — Firm trends (month by month)

- No migration. `GET /api/v1/audit-practice/inspection/trends?months=12` (6 to 36 allowed; 12 if not given) returns, for each of the last months, counts of: engagements opened, reports issued, misstatements recorded, quality checks done, deficiencies raised, and hours logged. Months with nothing recorded show zero. Every query is limited to the firm.
- `TrendRules` (month list, bounds, zero-filling) and `InspectionService.trends`; read permission, same module guard as the inspection summary.
- Front end: `FirmTrends.tsx`, at the bottom of the Inspection section, with a 6/12/24-month choice, small bars per month and totals.
- Limits: counts of what was recorded, in the month it was recorded (engagements by creation date, misstatements by entry date, reports by issue date). No targets, no scores, no comparison with other firms, and nothing says a month is good or bad. The data is only what is in this system.

## 0610 — Tick marks and tie-outs

- `V1231`: `ap_tick_marks` (the firm's own legend: a symbol of up to four characters and what the firm means by it; unique by symbol per firm). A trigger fixes the symbol and meaning once added and blocks deletes, so a tick mark can only be switched off. `ap_tieouts` (per engagement; two named sources with an amount each; the difference is computed by the database; an explanation; an optional workpaper and tick mark). A trigger blocks adding, changing or removing a tie-out tied to a locked workpaper.
- `TieOutRules`, `TieOutService` (`auditPracticeTieOutService`), `TieOutController` (`auditPracticeTieOutController`): `GET/POST /api/v1/audit-practice/tick-marks`, `POST /tick-marks/{id}/active`, and `GET/POST/PUT/DELETE /engagements/{id}/tieouts`. A tie-out shows as agreeing when the two figures are equal, as explained when they differ and an explanation is written, and as not explained otherwise. Changes need an open engagement status (planning to reporting) and manage permission.
- Front end: `EngagementTieOuts.tsx` on the engagement after the samples, with the firm tick-mark legend underneath.
- Limits: no tick marks are supplied (the firm writes its legend); a tie-out does not decide whether a difference matters or conclude anything; ticks are not placed on individual lines of a workpaper or a sample, only on a tie-out; no history table (tie-outs are working data, protected once the workpaper is locked); tie-outs are not counted in the inspection summary.

## 0611 — High-value selection

- `V1232`: the sample selection method list gains `HIGH_VALUE`. Existing samples are untouched.
- `SampleRules`: every item at or above a threshold is selected, plus a random draw of the stated size (0 allowed) from the items below it, using the recorded seed (same population, threshold, size and seed give the same items). Needs an amount on every line and a threshold above nil; the draw cannot exceed the items below the threshold; at least one item must result. The basis text records the threshold, the counts and the seed. `SelectBody` gains an optional `threshold`.
- Front end: a "High value items plus random of the rest" method with a threshold field; for this method the size field means the random draw from the rest.
- Limits: the firm chooses the threshold and writes the reason; it is a selection, with no statistical claim, and the items above the threshold are not weighted into any projection.

## 0612 — Link a firm's client to the client's own business, by consent

- `V1233`: `ap_client_links` (firm, client, one-time code kept only as a fingerprint, the business tenant once it accepts, who consented and when, the access end date, a scope note, and how it ended) and an append-only `ap_client_link_events`. Database rules: one open link or unused code per client; one active link per firm and business; a firm cannot link to itself; a link goes pending to active or ended, and active to ended, never back; once accepted, the consent (who, when, until, scope) cannot be changed; an ended link is final; links are never deleted.
- Firm side (`ClientLinkService`, firm-scope scan covers it): `GET/POST /api/v1/audit-practice/clients/{id}/links`, `/links/{lid}/cancel`, `/links/{lid}/end` (reason needed). The code (12 characters, ambiguous characters left out) is shown once when created and works for 7 days, once.
- Business side (`BusinessLinkService`, deliberately outside the firm-scope scan, because the code lookup crosses firms by design and every other statement is limited to the business's own tenant): `GET /api/v1/audit-practice/business/firm-links`, `/lookup`, `/accept` (1 to 366 days, 90 by default, optional scope note), `/{id}/end` (reason needed). Needs the existing `EXTERNAL_AUDIT_INVITE` permission, so the business does not need the audit-firm permissions. A refused code gives one message that does not say which part was wrong.
- Front end: "Link to the client's HandyFlow business" on the client page in the firm workspace; "Audit firms linked to your business" under Auditor Access on the business side.
- **A link shares nothing by itself.** No business data reaches the firm in this patch. What the firm may read through an active link (the items the business has shared, evidence requests mapped to the firm's PBC list) comes in following patches and will check the link is active and unexpired on every read.
- Limits: no limit on wrong code attempts (the code has about 60 bits, so guessing is not realistic, but a limiter is worth adding); an expired access period shows as expired and is not ended in the database; the firm cannot see the business's name until later steps; ending needs the business's `EXTERNAL_AUDIT_INVITE` permission or the firm's manage permission.

## 0613 — What a linked client has shared, read by the firm

- `V1234`: the link history gains a `VIEWED` action.
- `ClientSharedService` (inside the firm-scope scan): `GET /api/v1/audit-practice/clients/{id}/shared`. Needs read permission and an **active, unexpired** link, checked on every read. It reads, from the business's own tenant only: live shares of evidence and control exceptions (shares not limited to one of the business's own engagements) and findings the business marked as shared. Evidence and exception details are metadata only; files are not downloaded. Each read adds a `VIEWED` event to the link.
- Business side: the linked-firms panel shows how many times the firm has looked and when last.
- Front end: "See what the client has shared" on the client page, fetched only when pressed (so nothing is recorded unless someone looks).
- Limits: read-only, no download of files; no engagement-scoped sharing to a firm yet (shares limited to one business engagement are hidden from the firm); the evidence-request module is not connected to the firm's PBC list yet; there is no per-item "firm opened this" record, only a view count and last view.
- Reading business tables from the firm module is by SQL, not by Java dependency, because the firm module may depend only on `shared` and `billing`. Each statement is limited to the business tenant read from the active link and the firm-scope scan covers the file.

## 0614 — Load an export from an accounting package

- Front end only; no migration and no backend change. `tabularImport.ts` (pure, tested) and `ImportAssistant.tsx` sit above the text box on the trial balance and journal imports. The person chooses a CSV or text file (or pastes the export), the assistant reads the delimiter (comma, semicolon or tab), guesses which column is which from the headings, and shows dropdowns to confirm or change each. It then shows the first lines and, on "Use these lines", fills the existing import box with tab-separated lines. The normal import button and the server's own checks still apply.
- Numbers are read as exports write them: spaces and R or other currency signs, (500) and 500- as negatives, 1,234.50 and 1.234,50 and 1234,50. A trial balance may come as Debit and Credit columns or as one signed Balance column (positive is debit, negative is credit). Journal dates are read as day/month/year or month/day/year as chosen, or ISO; impossible dates are refused. A bad line is listed with its line number in the file.
- The file is read in the browser and nothing is sent until the usual import is pressed. Limit 5 MB.
- Limits: it does not depend on any one package's layout, so it is not tested against real Sage, Xero or QuickBooks exports (none were available here); the person confirms the columns. Excel files must be saved as CSV first (no spreadsheet library is added). It is not a live connection to a package: that needs each vendor's own API access and terms.

## 0615 — Draft financial statements from the trial balance

- `V1235`: `ap_fs_lines`, the firm's layout for an engagement's statement lines: each caption (the same captions used in the account map, matched ignoring case) is classed as asset, liability, equity, income or expense, placed under a heading the firm chooses, with an order. No headings are supplied.
- `StatementRules` (pure), `StatementService`, `StatementController`: `GET/POST/PUT/DELETE /api/v1/audit-practice/engagements/{id}/statement-lines` and `GET /statements`. The draft is worked out each time from the latest current and prior trial balances (through the lead schedule) and the layout; nothing is stored. Assets and expenses show as they are, liabilities, equity and income with the sign turned. Profit or loss is income less expenses and is shown inside the statement of financial position, so assets are checked against equity plus liabilities plus the result, and any difference is shown and flagged. A year with no trial balance shows dashes, not zeros. Captions with a balance but no layout are listed as "not in the draft". Layout changes need an open engagement status and manage permission.
- Front end: `EngagementStatements.tsx` after the lead schedule, with a CSV download of the draft.
- Limits: a draft only: no notes, accounting policies, directors' report, disclosures or cash flow statement; no comparatives restated; no consolidation; **no iXBRL tagging or CIPC filing** (that needs CIPC's current taxonomy and filing specification, to be checked against the source before anything is built); the classification is the firm's own, and the system does not say which framework applies; because the draft is not stored, it is not a signed or versioned statement.

## 0616 — Statement lines can carry a taxonomy element note

- `V1236`: adds `tag_element` (optional, up to 200 characters) to `ap_fs_lines`. Re-runnable.
- `StatementRules`: lines carry `tagElement`; the draft now carries the current and prior period-end dates; a tag, when given, must look like `prefix:ElementName`. The firm copies the element from the filing taxonomy; **none is supplied here and nothing is checked against the taxonomy**.
- Front end: an optional "Taxonomy element" field on each layout line, shown in the line list.
- Why: groundwork for a later filing-input sheet. CIPC's published technical guideline asks for Inline XBRL 1.1 against a CIPC taxonomy entry point, and the taxonomy files, mandatory element list and entry-point reference were **not** verified from the source here, so no iXBRL file is produced. Anything produced later would be a tagged draft for a CIPC-recognised tool or provider to validate, not a filing.
- Behaviour unchanged for lines with no tag.

## 0617 — Auditor Practice is its own module; External Audit is for the business

- `V1237`: the module key `auditpractice` is offered again as **Auditor Practice** (firm only); `externalaudit` keeps **External Audit** (business being audited only). `AUDITPRACTICE_*` permissions move to the `auditpractice` module. Every tenant with a firm profile (`ap_firms`) gets the new module with its existing status and trial date. Catalogue prices untouched (0). Re-runnable.
- Back end: the 27 firm controllers now require `auditpractice` instead of `externalaudit`. The business-side firm-link endpoints (`/business/firm-links`) still use `EXTERNAL_AUDIT_INVITE` and the External Audit module.
- Front end: new dashboard tile, sidebar entry and route `/auditor-practice/:section?` (Engagements, Clients, Methodology, Quality, Inspection summary, Firm profile). `/external-audit` now holds only the business screen; old `/external-audit/<firm section>` and `/audit-practice/...` links redirect to `/auditor-practice/...`.
- Why: V1214 merged the two sides, so a company's admin saw firm screens and a firm saw business screens. Separate modules mean each kind of tenant switches on only what it needs.
- Not changed: `ADMIN` still receives the `AUDITPRACTICE_*` permissions by default, but they only take effect where the Auditor Practice module is on. Existing firms keep access through the migration; a firm created later must switch the module on.
- Known unrelated failures: two `SectionedModulePage` breadcrumb tests fail with or without this patch.

## 0618 — External Audit (the business) laid out in sections; invite resend; last seen; business names in the auditor portal

- `V1238`: `auditor_access_grants.last_seen_at`. Re-runnable.
- Back end (`auditor` module):
  - `POST /api/v1/auditors/{id}/resend` (permission `EXTERNAL_AUDIT_INVITE`): a pending, not-yet-ended invite gets a new single-use link (7 days), the earlier link stops working, the email goes out again, and the new link is returned so the business can pass it on itself. An accepted, revoked or ended grant is refused. Recorded in the audit trail as `AUDITOR_INVITE_RESENT`.
  - `last_seen_at` is written when the auditor opens the business in the portal, at most once every ten minutes per grant; the grant list returns `lastSeenAt` and `inviteOpen`.
  - The portal's business list returns `businessName` (read through the identity module's tenant repository, which `auditor` already depends on).
- Front end:
  - `/external-audit` has sections: Overview, Auditors & audit firm, Requests & queries, Audit pack, Engagements. `AuditorAccessSection` takes a `view`; with none it shows everything as before, now with the invite form first.
  - The auditors table gains "Last seen" and a "Send again" button for pending invites; the new link can be copied.
  - The auditor portal shows each business by name (a short id if no name is found) instead of "Business Access #…".
- Not changed: who can see what; the link is a credential held by whoever has `EXTERNAL_AUDIT_INVITE`, as the invite email already was.
- Tests added: resend and last-seen rules on the grant, the seen-time throttle, the new screens and the portal names. `AuditorPortalIsolationTest` was updated for the new constructor argument; I could not run the Spring/JPA-based tests here, so they are untried.

## 0619 — A business can start the link to its audit firm

- `V1239`: `ap_business_link_invites`. The business creates a one-time code (shown once; only its fingerprint is kept) with 1 to 366 days of access and an optional scope note; that is its consent. One unused code per business at a time; a code works once, for 7 days; the code, period, note and creator never change; it is never deleted; it moves only from pending to used or cancelled. Re-runnable.
- `BusinessInviteService` (`auditPracticeBusinessInviteService`, deliberately outside the firm-scope scan like `BusinessLinkService`: the code lookup crosses tenants by design).
  - Business: `GET/POST /business/firm-invites`, `POST /business/firm-invites/{id}/cancel` (permission `EXTERNAL_AUDIT_INVITE`).
  - Firm: `POST /clients/{id}/links/redeem/lookup` (shows the business name, days and scope, nothing else) and `POST /clients/{id}/links/redeem` (`AUDITPRACTICE_MANAGE`). Redeeming makes an ACTIVE link on that client with the consent the business gave, starts the access period on that day, writes an `ACCEPTED` history event, and marks the code used. It refuses a used, expired or unknown code with the same message, an inactive client, a client that already has an open link, and a business already linked to the firm.
- Front end: "Start a link to your audit firm" in the company's linked-firms panel (code shown once, cancel while unused); "Code from the client" with a check step on the client's link section. The firm-started code flow is unchanged.
- Limits: no limit yet on wrong-code attempts (the code is 12 characters from a 31-letter set); the firm must check the business name before linking, since a code is not tied to a particular client.

## 0620 — Release to client: a firm sends issued documents to a linked business

- `V1240`: `ap_client_releases` and `ap_client_links.releases_allowed` (default true, switchable by the business at any time; not part of the consent fixed once a link is active). A release is a snapshot (title, text, source version) of an issued document; it never changes, is never deleted, can be sent once per document (a new version is a new release), and is never sent to the firm's own business. The business can acknowledge receipt, once. Re-runnable.
- What can be released, and only at these stages: an **engagement letter** (issued or signed), a **representation letter** (requested, for the client to sign), an **audit report** (issued). **Workpapers, the firm's file, misstatement schedules and draft statements are not releasable.**
- Who receives: only the business with an **active, unexpired link that allows documents**. After a link ends or expires the business keeps what it was sent; the firm cannot send more.
- `ReleaseRules` (pure), `ReleaseService` (firm; in the tenant-scope scan), `BusinessReleaseService` (business; outside the scan like `BusinessLinkService`), `ReleaseController`.
  - Firm: `GET/POST /engagements/{id}/releases`.
  - Business: `GET /business/firm-releases`, `GET /business/firm-releases/{id}`, `POST /business/firm-releases/{id}/acknowledge`, `POST /business/firm-links/{id}/releases` (allow or stop).
- Front end: "Send to the client" on each engagement; a "From your auditors" section in External Audit; a per-link "Stop documents from …" button.
- Acknowledging receipt is not a signature and the screen says so. Signing a representation letter is still recorded by the firm when it receives it; electronic signing is a separate item.
- Existing active links get `releases_allowed = true`, so a firm can send documents as soon as this is applied; the business can stop it per link.

## 0621 — Request bridge: the firm's request list reaches the company's requests inbox

- `V1241`: `audit_firm_requests` (business tenant, firm tenant, engagement, PBC item, link, and the company's evidence request; one per firm PBC item; not updatable or deletable) and `ap_client_links.requests_allowed` (default true, switchable by the business per link).
- A firm user sends a PBC item whose status is Requested; it becomes an evidence request in the company's own inbox (raised by the firm's name). Only over an active, unexpired link that allows requests.
- `FirmRequestBridgeRules` (pure), `FirmRequestBridgeService` (`auditorFirmRequestBridgeService`) and `FirmRequestBridgeController` under `/api/v1/audit-practice/engagements/{id}/client-requests`: list, send, detail, approve, send back (reason required), comment, and download a submitted file. READ for GET, MANAGE for POST.
- The firm sees only requests it sent. Every query is scoped to the firm's tenant; a different firm sees nothing. File downloads are recorded in the audit trail (`FIRM_DOWNLOADED_REQUEST_FILE`).
- Business side: `POST /business/firm-links/{id}/requests` ("Stop requests from …" / "Allow requests from …" in the linked-firms panel).
- Front end: "Send PBC-001 to the client" on each unsent request; once sent, a status line, "Review" with rounds, files, comments, approve, send back and comment.
- Limits: the `auditor` module cannot use `FeatureGuard` (it does not depend on billing), so access is checked by the `AUDITPRACTICE_*` authority and the link. The firm's own PBC status is not changed automatically by the company's reply; the firm marks it received or accepted as before. Existing active links get `requests_allowed = true`.
- Tests: bridge rules; send/review/approve/send-back screens; the business switch. Not run: Spring context, Modulith and architecture tests, and an endpoint-level cross-tenant test.

## 0622 — Confirmation network: a third party answers an audit confirmation from a one-time link

- `V1242`: `ap_confirmation_links` (only the SHA-256 of the token is stored; one live link per confirmation; 1 to 90 days, default 30; optionally shows the books amount) and `ap_confirmation_responses` (one answer per link; what the other party said can never be changed or deleted; the firm's review fields change once, from PENDING to ACCEPTED or DISMISSED, and setting aside needs a reason).
- Firm (`ConfirmationLinkService`, in the tenant-scope scan; `/api/v1/audit-practice/engagements/{id}/confirmation-links`): make a link for a confirmation that is Sent or No reply (the link address is shown once), cancel it, see answers, accept or set aside. READ to view, MANAGE to change; blocked on a closed engagement.
- Other party (`ConfirmationPublicService`, outside the scan because the token is looked up across tenants; `GET/POST /api/v1/audit-practice/public/confirmations/{token}`, no login): sees the firm, the audited entity, who is asked, the account reference, and the books amount only if the firm chose to show it. Opening the page changes nothing. Every failure says the same thing ("This link is no longer open"). One answer per link, decided by a single claim on the link row. Added to `SecurityConfig` as public and to the rate limiter (60 per 10 minutes per client).
- An answer is never applied by itself. Accepting puts it into the register through the existing reply rules, as a reply received directly from the other party, using the books amount if they agreed to a shown amount, otherwise the amount they gave; the explanation is the firm's note, else the other party's comment. Setting aside keeps the answer on file with the reason.
- Front end: "Make a link for CONF-…", the answer review under each confirmation, and a public page at `/confirm/:token`.
- Limits: no email is sent from here; the firm sends the link itself. The link proves only that the sender has it, not who they are, so the firm still judges whether the answer is credible. This does not claim to meet any standard for external confirmations. No reminders yet, and no attachments from the other party.
- Tests: link rules (6), the firm and public screens (7). Not run: Spring context, Modulith and architecture tests, an endpoint-level cross-tenant test, and the security and rate-limit configuration in a running app.

## 0623 — A limit on wrong link codes

- `V1243`: `ap_code_attempts` (tenant, kind, time). `CodeAttemptGuard` (`auditPracticeCodeAttemptGuard`) records each refused code in its own transaction, so the count survives the request being rolled back, and refuses further attempts (HTTP 429) once a tenant has 10 refused codes in the last 60 minutes. This holds even for a correct code until the window passes.
- Applies to both ways a code is entered: the firm redeeming a company's code (`BusinessInviteService` lookup and redeem) and the company accepting a firm's code (`BusinessLinkService` lookup and accept). Counted per tenant and per direction. A code that is expired, already used, or from the tenant's own side counts as a refused code, since the user is told nothing about which it was.
- Limits: it is per tenant, not per user or address, so one user in a firm who mistypes repeatedly can pause the others for up to an hour. Rows older than a day are deleted when a new failure is recorded.
- Tests: `CodeAttemptRulesTest`; the SQL on scratch Postgres (counts, window, per-tenant and per-kind separation, kind check). Not run: the guard inside a live transaction (REQUIRES_NEW), the Spring context.

## 0624 — Joint audits: a record on the engagement

- Based on the IRBA *Guide for Registered Auditors: Joint Audit Engagements* (revised May 2024), read for this patch. A joint audit is two or more separate firms auditing the same financial statements together and signing one report; a shared or subcontracted audit is different and is not recorded here.
- `V1244`: `ap_joint_audits` (one per engagement: agreement date and where it is kept, the process for differences of opinion, the date archiving was confirmed), `ap_joint_firms` (at most one marked as your own; independence and quality management dates), `ap_joint_allocations` (area, basis, which firm or jointly, agreed date, date those charged with governance were told), `ap_joint_crossreviews` (stage, whose work, working paper review or inquiry only, what, who, when), `ap_joint_differences` (open, then resolved or closed as not resolved, with an outcome and date).
- `JointAuditRules` (pure), `JointAuditService` (in the tenant-scope scan), `JointAuditController` at `/api/v1/audit-practice/engagements/{id}/joint-audit` (READ to view, MANAGE to change; changes only while the engagement is open).
- "Still to record or check" is a list of prompts: fewer than two firms, no firm marked as yours, no agreement or process for differences, missing independence or quality management dates per firm, division of work missing, not agreed or not communicated to governance, no working paper cross-review of each firm at planning, execution and completion, cross-reviews by inquiry only, open or unresolved differences, archiving not confirmed. An empty list does not mean the engagement complies with anything, and the screen says so.
- The other firms are named, not linked: they are not tenants here and do not see the file. Sharing the file with another firm is not built. Joint signing of the report and the joint management representation are not built either.
- The guide does not address fronting risk, so nothing here claims to.
- Front end: "Joint audit" section on the engagement (arrangement, firms, division of work, cross-reviews, differences of opinion). It is hidden on a normal engagement unless the user can manage it.
- Tests: rules (7), screen (5). V1244 ran twice on scratch Postgres; 7 expected errors. Not run: Spring context, Modulith tests.

## 0625 — Email the confirmation link

- `V1245`: `ap_confirmation_links.emailed_to` and `emailed_at`.
- When making a link the firm may give an email address. The address is checked (format, length, no line breaks), and an email is queued through the platform's `EmailService` with the firm's name, the audited entity, who is asked, the account reference, the link and its last day. Names are HTML-escaped; the subject cannot carry a line break. Nothing from the working papers is in the message, and the books amount is not in the email (it appears on the page only if the firm chose to show it).
- The link is still shown to the firm once, because `EmailService` sends in the background and only logs a failure. The screen says the email was queued, not that it arrived. The live link shows who it was emailed to and when.
- A reminder is a new link: the earlier link is cancelled and a new one made and emailed, because only a hash of the token is stored and the original cannot be resent.
- Not built: reminders on a schedule, delivery tracking, replies by email.
- Tests: address checks, escaping and subject (2 added to the link rules tests), the email option on the screen. V1245 ran twice on scratch Postgres. Not run: a real send.

## 0626 — Methodology starter drafts

- `MethodologyStarters`: seven generic programmes (cash and bank, trade receivables, inventory, trade payables and accruals, revenue, payroll, property plant and equipment; each with 5 or 6 procedures with an objective, assertion and test type) and four workpaper outlines (planning memorandum, walkthrough record, control test record, completion memorandum). Plain wording; no standard paragraph numbers and no claim of conformity. Every one carries the notice that nobody qualified has reviewed it for the firm.
- `POST /api/v1/audit-practice/methodology/starters` (MANAGE) adds them through the library's own create, procedure and text methods, so they arrive as version 1 in DRAFT. Nothing is published: the library's rule that a second person with an approving firm role publishes still applies. A template the firm already has under the same name and kind is left alone; the answer says how many were added and skipped. Running it twice adds nothing the second time.
- Front end: "Add starter drafts" on the Methodology tab for users who can manage, with the notice beside it. The page text now says starters are optional and unreviewed.
- No migration.
- This content is general-purpose and written for this product, not taken from any firm's or body's methodology. A firm should replace or heavily edit it. I have not had it checked by an auditor.
- Tests: the bundled content passes the library's own rules, carries the notice, cites no ISA paragraph and claims no conformity (4); the screen (2 added). Not run: the import against a live database.

## 0627 — Front-end gaps: sharing with auditors, shared findings

Found by checking every backend endpoint against the front end. Three endpoints groups had no screen. No backend or migration change.

- **Company: "Shared with auditors"** (External Audit section `shared`, also in Settings > Auditor access). Lists what has been shared with the business's auditors, including withdrawn items with who, when and why. Share a control exception, or a file attached to one, and withdraw a share; both need a written reason. Buttons show only with `EXTERNAL_AUDIT_SHARE`, `AUDIT_EXTERNAL_SHARE` or `AUDIT_ADMIN`; others see the list read-only.
- **Internal Audit: share a closed finding.** A control on each CLOSED finding to share it with external auditors (reason required) or stop showing it. Findings stay private until shared. Share needs `AUDIT_ADMIN` or `AUDIT_EXTERNAL_SHARE`; stop-showing needs audit manage.
- **Auditor portal: "Internal Audit findings" tab** on a business, listing the closed findings the business shared (severity, root cause, recommendation, management response, reopen history, reason shared). A failed findings call does not hide exceptions or evidence.
- Limits: the shares screen shares with every auditor of the business, not one engagement. Files can only be shared through an exception they are attached to, as there is no general evidence list. `/risks/history` still has no screen.
- Tests: panel (5), finding control (3), portal tab (2), section list and view switch updated. `tsc` clean. Not tested in a browser.

## 0628 — Whole-listing analysis of journals

- `JournalAnalysis` (pure) and `GET /api/v1/audit-practice/engagements/{id}/journals/{jid}/analysis?windowDays=` (READ; changes nothing). No migration.
- **First digits:** count of each leading digit 1 to 9 across the non-zero line amounts, with the share seen, the share a first-digit (Benford) pattern would give, the difference in percentage points, and the average difference. With fewer than 300 amounts the screen warns that chance moves the pattern a lot. That 300 is this product's caution, not a standard. No pass or fail is given.
- **Possible duplicates:** lines on the same account, same side (debit or credit) and same amount in different entries, on the same day or within a window of 0 to 31 days that the user sets. The same entry repeated is not counted. Up to 100 groups, 10 entries each.
- **Gaps in entry numbers:** for numbers that are a prefix followed by digits (J001, S12), the numbers missing between the lowest and highest, per prefix, as ranges. Prefixes with one entry are skipped.
- The screen runs it only when asked, and every result carries the note that these are things to look at: the listing may be a subset of the ledger, and a missing number or a like entry can have an ordinary cause.
- Not built: stratified sampling, anomaly scoring, analysis across several listings, drilling from a digit to its entries.
- Tests: `JournalAnalysisTest` (5); two screen tests. Scope test passed. Not run: the endpoint in a running app.

## 0629 — Stratified sample selection

- New selection method `STRATIFIED` beside random, systematic, monetary-unit and high-value. `V1246` only widens the allowed list on `ap_samples.selection_method`; existing samples are untouched.
- The firm gives band limits (for example `10000, 100000`: three strata, below the first, between, at or above the last; up to 9 limits) and how many to draw at random from each stratum (`SelectBody` gained `bands` and `sizes`, as text). Asking for as many as a stratum holds takes all of it. Rules: limits above nil and rising; one number per stratum; no stratum asked for more than it holds; an amount on every line; at least one and at most 2,000 items.
- Same seed, population and settings give the same items. The basis text records the bands, how many were drawn from how many in each, and the seed, and the existing population fingerprint is kept. Tested like any other sample.
- Front end: "Stratified by amount bands" in the selection method list, with fields for the limits and the numbers to draw; the sample-size box is hidden for it.
- No statistical claim is made (no sizing, no projection of results). The firm chooses the bands and sizes.
- Tests: 4 added to `SampleRulesTest` (16 pass), one screen test, two existing request-body expectations updated. V1246 ran twice on scratch Postgres and the constraint accepted STRATIFIED and refused an unknown value. Scope test passed. Not run: the select call in a running app.

## 0630 — Risk history on the engagement

- The endpoint `GET /api/v1/audit-practice/engagements/{id}/risks/history` already existed and kept every add, change and removal; nothing in the front end showed it. The Risk assessment section now has "Show risk history", loaded only when asked. Each line gives the action, when, the area, the final rating, and the suggested rating with the recorded reason where they differ, plus the significant and fraud flags. Removed risks stay listed with their last state.
- Not shown: who made the change (the history stores a user id, and the endpoint returns no name).
- Front end only; no backend or migration change.
- Tests: 2 added (loads on demand and lists added/changed/removed; empty and failed states). `tsc` clean; 217 auditpractice tests pass. Not tested in a browser.

## 0631 — Share with one engagement only

- The backend already let a share name an engagement (a share for an engagement is shown only to auditors whose access belongs to it). The Shared with auditors screen from 0627 did not offer it. It now has a "Who sees it" choice when sharing: every auditor of the business (the default), or only auditors on one of the business's external audit engagements (archived ones are not offered). The list says which engagement a share is limited to.
- Front end only; no backend or migration change.
- Not done: Internal Audit findings still go to every auditor of the business, because a finding has no engagement field; limiting them needs a column and a rule in the portal query. Not done yet because it changes the portal's findings query and is better decided on its own.
- Tests: one added; two existing request bodies now carry `engagementId`. `tsc` clean; 66 settings tests pass. Not tested in a browser.

## 0632 — Limit a shared Internal Audit finding to one engagement

- `V1247`: `audit_findings.external_engagement_id` (nullable). Empty, which is every existing share, means every auditor of the business, as before.
- Sharing a closed finding (`POST /api/v1/internal-audit/findings/{id}/share-externally`) may now carry an `engagementId`. The auditor portal's findings list shows a finding only to auditors whose access belongs to that engagement (the same rule the evidence and exception shares use, `AuditShareRules.visibleTo`). Sharing again sets the scope afresh; withdrawing and reopening work as before; the share is recorded in the audit trail with its scope.
- The portal findings call now requires the auditor's usable grant by the same route as exceptions and evidence (it gave the same refusal before).
- The finding's response carries `externalEngagementId`. The finding screen has a "Who sees this finding" choice (every auditor, or one active engagement) and says which scope a shared finding has.
- Not checked on the server: that the engagement id belongs to this business. A wrong id makes the finding visible to nobody (it fails closed), because no grant can match it. The screen only offers the business's own engagements. Internal Audit cannot look up external audit engagements without a module dependency, so I did not add the check.
- If the person sharing cannot list external audit engagements, the choice shows only "every auditor".
- Tests: `FindingExternalScopeTest` (3, domain plus visibility rule), one screen test added and two expectations updated. V1247 ran twice on scratch Postgres. Scope test and `tsc` pass. NOT run: `FindingExternalScopeTest` (the shim cannot compile the JPA entity) and the portal query on a live database.

## 0633 — Fix six compile errors found by the first full build

The first real `mvn` build of 0595 to 0632 failed with six errors. I cannot run Maven or load Spring here, so these were missed.

- `GroupComponentController` and `QualityManagementController` (two places): `ResponseBody` meant Spring's annotation, because the service's nested `ResponseBody` record came in by wildcard import. Now written as `GroupComponentService.ResponseBody` and `QualityManagementService.ResponseBody`. These were in earlier patches, not 0632.
- `ReportService` (two places): `one(...)[0]` is an `Object`; it is now cast to `String` for `ReportRules.editProblem`.
- `InternalAuditService`, reopen finding: my `sed` in 0632 changed two audit trail lines; the reopen one referred to `req.engagementId()`, which a reopen request does not have. Put back as it was.
- Checked that no other nested record in these modules is named like a Spring annotation (`RequestBody`, `ResponseBody`, `PathVariable`, `RequestParam`, `Valid`) except `WorkpaperController`, which declares its own.
- No behaviour change.

## 0634 — Auditor Practice menu missing from the sidebar

Found by running the app. `/auditor-practice/engagements` opened the Engagements page but the sidebar still showed the list of all modules, with no Auditor Practice sections (Engagements, Clients, Methodology, Quality, Inspection summary, Firm profile), so the other pages could not be reached from the menu.

- Cause: `AUDITOR_PRACTICE_SECTIONS` (added in 0617) was never added to the registry in `moduleSections.ts` that the sidebar uses to choose a module's menu from the URL. External Audit was in it; Auditor Practice was not.
- Fix: added it to the registry. No other change.
- Tests: two added (every Auditor Practice page path finds the Auditor Practice menu; the External Audit and Auditor Practice menus stay apart). `tsc` clean. The 2 known breadcrumb tests in `SectionedModulePage` still fail as before.
- Why my earlier checks missed it: my tests rendered the pages, not the sidebar, and I had not run the app. Please tell me what else looks wrong on screen.

## 0635 — External Audit "Engagements" no longer jumps to Auditor Practice; more on the add-client form

Found by running the app.

- **Bug:** External Audit's own Engagements section (the business's audit engagements) was caught by the redirect for old firm links, so it opened the firm's Engagements in Auditor Practice. The redirect now leaves `engagements` alone, since External Audit has that section; the firm sections that exist only in Auditor Practice (clients, methodology, quality, inspection, firm) still redirect. An old bookmark of `/external-audit/engagements` that meant the firm's page now opens the business's page, which is the cost of both modules using one name.
- **Add client:** the form took only a name. The server already accepted a registration number and industry; the form now has both as optional fields, and says that legal entities (with their own registration number, type, country and currency) and contacts are added after opening the client. Only the name is required.
- Tests: the redirect (firm section redirects, Engagements stays), the client form (2). `tsc` clean; 227 tests pass in auditpractice, external-audit, auditor-practice.

## 0636 — Industry scan of Auditor Practice (document only)

Added `docs/auditor/06-INDUSTRY-SCAN-2026-12-10.md`. No code, migration or test changed.

- Compares what we built against what Caseware, CCH Axcess and Draftworx say they offer now, and against IRBA Rule 4, the reportable-irregularity duty (s45), POPIA incident rules and the SARS audit-file guide.
- Checks the data we hold against what a firm needs, and lists a production-readiness table.
- Main gaps found: reportable-irregularity register; assembly due date and retention warning; client and engagement flags (public-interest or listed, framework, year-end, first year, previous auditor); management letter and communications register; engagement file export; post-assembly lock and change log; access log; evidence stored as files with a hash; firm-side use of the platform audit trail.
- Honest limits: competitor points come from vendor pages and trade press, not trials; no prices checked; South African points are planning labels for counsel to confirm; items marked "not checked" were not read.

## 0637 — Client and engagement profile (public-interest flag, framework, year-end, first year, previous auditor)

From the industry scan (`06-INDUSTRY-SCAN-2026-12-10.md`, gap 3). Behaviour-preserving: two new tables, nothing existing changed, nothing required.

- Migration `V1248`: `ap_client_profile` (public-interest or listed flag, reporting framework IFRS / IFRS_SME / GRAP / OTHER, year-end month and day, first audit year, previous auditor, tax and VAT numbers, address) and `ap_engagement_profile` (public-interest and framework overrides, first-year flag, note). A row exists only after the firm saves. Re-runnable.
- `ProfileRules` (pure), `ProfileService` (firm-scoped, added to the tenant-scope test), `ProfileController` with `GET/PUT /api/v1/audit-practice/clients/{id}/profile` and `/engagements/{id}/profile`. Read needs `AUDITPRACTICE_READ`, save needs `AUDITPRACTICE_MANAGE`. The engagement view returns the effective values: its own when set, otherwise the client's.
- Front end: `ProfilePanels.tsx`, shown on the client page and at the top of the engagement page. Read-only without manage permission; a half-filled year-end is refused before saving.
- Tests: `ProfileRulesTest` (5, pass), `Profile.test.tsx` (6); 224 auditpractice and auditor-practice tests pass; `tsc` clean; V1248 ran twice on scratch Postgres and its 3 bad rows were refused.
- Honest limits: nothing reads these flags yet (the assembly deadline and irregularity register will). Spring wiring, the controller and the service were not run here (no Maven jars); `AuditPracticeTenantScopeTest` passes with the new file added. A framework list is a label only; the firm decides what applies.

## 0638 — File assembly due date and retention warning

From the industry scan (gap 2). No migration; nothing is blocked.

- `FileAssemblyRules`: `dueDate` (report date + 60 days), `deadline` (NO_REPORT, DUE, OVERDUE, ON_TIME, LATE with days left) and `retentionWarning` (a note when the keep-until date is before report date + five years). The 60 days and five years are planning labels from the IRBA rule on assembly and retention (Gazette 49757, notice 512), for the firm's technical partner to confirm.
- The file assembly view (`FileAssemblyService.Overview`) now returns `deadline` and `retentionWarning`; the inspection summary rows return `assemblyStatus` and `assemblyDue`. The recording rule is unchanged: a shorter date is still accepted, with the warning.
- Front end: a line on the engagement's file assembly section ("Due ... · 20 days left", or "Overdue ..." in bold), the warning text, an "Assembly due" column on the inspection summary, and two CSV columns. The old sentence "none is suggested" now says a note appears under five years and that nothing is blocked.
- Tests: `FileAssemblyRulesTest` 5 pass (3 new); front end 3 new tests and one changed CSV expectation; `tsc` clean; tenant-scope test passes.
- Honest limits: the report date is the issued date of the engagement's issued report (the existing queries assume one issued report per engagement). No alert or email is sent when a file goes overdue (that needs a scheduled job, still open). Spring wiring not run here.

## 0639 — Register of reportable irregularities and non-compliance

From the industry scan (gap 1). Off until the firm records something; nothing is sent anywhere.

- Migration `V1249`: `ap_irregularities` and `ap_irregularity_history`. Triggers refuse deletes, changes to the details, and any change or clearing of a recorded date, outcome or conclusion; the history cannot be changed or deleted. Re-runnable (ran twice on scratch Postgres; 9 expected refusals checked: bad category, notice before first report, second report without an outcome, changed and cleared dates, changed description, deletes, history edits).
- `IrregularityRules` (pure): create, conclude, first report, notice to the board, second report, and a tracker counting 3 and 30 days from the first report (planning labels from section 45 of the Auditing Profession Act, for the firm's technical partner to confirm). `IrregularityService` (firm-scoped, in the tenant-scope test), `IrregularityController`: `GET /api/v1/audit-practice/irregularities` (open matters, overdue first), `GET` and `POST /engagements/{id}/irregularities`, and `POST /irregularities/{rid}/conclude`, `/first-report`, `/board-notice`, `/second-report`. Reads need `AUDITPRACTICE_READ`; writes need `AUDITPRACTICE_MANAGE` and, for every action after creation, a partner or manager on the engagement team.
- The first report is for the reportable-irregularity category only; a non-compliance matter is closed with a note. The register never says whether a matter is reportable.
- Front end: a section on the engagement page and a list of open matters on the inspection summary.
- Tests: `IrregularityRulesTest` 6 pass; `Irregularities.test.tsx` 9; 236 auditpractice and auditor-practice tests pass; `tsc` clean.
- Honest limits: it does not send reports or emails, and has no alert when a date passes (that needs the scheduled job still to come). The user id in the history has no name beside it yet. A matter is tied to one engagement. Spring wiring not run here.

## 0640 — Management letters and communications with those charged with governance

From the industry scan (gap 4). Off until the firm records something; nothing is sent.

- Migration `V1250`: `ap_communications` (kind MANAGEMENT_LETTER or GOVERNANCE_COMMUNICATION, title, addressee, summary, DRAFT or ISSUED), `ap_communication_points` (kind, firm-chosen severity HIGH/MEDIUM/LOW, text, recommendation, status OPEN/RESPONDED/RESOLVED) and `ap_communication_point_events` (dated responses, resolutions and reopenings, append-only). Triggers: an issued communication cannot be changed or deleted; its points cannot be changed or deleted (only their status moves); events cannot be changed or deleted. Re-runnable; ran twice on scratch Postgres and the 9 expected refusals were checked.
- `CommunicationRules` (pure), `CommunicationService` (firm-scoped, in the tenant-scope test), `CommunicationController` under `/api/v1/audit-practice/engagements/{id}/communications`: list, create, edit and delete a draft, add, edit and remove points in a draft, issue, and record a response, resolution or reopening. Read needs `AUDITPRACTICE_READ`; writes need `AUDITPRACTICE_MANAGE`; issuing also needs a partner or manager on the engagement team.
- Front end: a section on the engagement page with draft, issue and per-point response controls; an issued communication offers only dated responses.
- Tests: `CommunicationRulesTest` 5 pass; `Communications.test.tsx` 5; 241 auditpractice and auditor-practice tests pass; `tsc` clean.
- Honest limits: severity and kinds are the firm's labels; nothing classifies a deficiency under any standard and no letter text is supplied. The screen starts a draft and adds points, but editing a draft's title or summary has an endpoint and no screen yet (delete and restart). Open points are not yet carried to next year's engagement (roll-forward does not copy them). The history shows a user id with no name. A scheduled-job check for stale open points is not built. Spring wiring not run here. A lesson recorded: `AuditPracticeTenantScopeTest` reads any `.count(` call as a statement, so a stream `.count()` in a scanned service fails it; use a loop.

## 0641 — Time and budget report with CSV

From the industry scan (gap 8). No migration; reads the time entries and budgets from 0580.

- `TimeReportRules` (pure: period check, over-budget test), `TimeReportService` (firm-scoped, in the tenant-scope test) and `GET /api/v1/audit-practice/time-report?from=&to=` (needs `AUDITPRACTICE_MANAGE`, because hours by person are personal). It returns one row per engagement (budget hours, fee budget, hours and billable hours in the period, hours to date, percent used, over budget, last entry) and one row per person (hours, billable hours, engagements).
- Front end: a "Time and budget" panel on the inspection summary for people with the manage permission, with a period picker and a CSV download of the engagement rows.
- Hours only: no rates are held, so it neither values the time nor creates invoices. Whether invoices should go through Accounting is still your open question.
- Tests: `TimeReportRulesTest` 2 pass; `TimeReport.test.tsx` 5; 246 auditpractice and auditor-practice tests pass; `tsc` clean. The two queries were run on scratch Postgres against stand-in tables and returned the expected figures.
- Honest limits: the person list shows the name from the users table (blank if none). The CSV has engagement rows only, not people. Not run here: Spring wiring and the endpoint.

## 0642 — Log of changes after file assembly; team locked once completed

From the industry scan (gap 6). Off until the firm records a change.

- What was already true (read in the code): once an engagement is COMPLETED it can only move to ARCHIVED, and the planning, request, evidence, workpaper, sample, misstatement, representation, report and similar services refuse edits outside their working statuses. So the file is effectively locked from completion; recording assembly does not add a second lock.
- Gap closed: **removing a team member** had no status check, so a completed engagement's team could be changed. It now refuses for declined, completed and archived engagements, like adding a member already did.
- Migration `V1251`: `ap_post_assembly_changes` (date, who made it, what, why, who recorded it), append-only by trigger, and tied to an assembled file (a change cannot be logged before assembly). Re-runnable; ran twice on scratch Postgres and the 3 expected refusals were checked (no assembled file, empty text, edit and delete).
- `FileAssemblyRules.changeProblem`; `FileAssemblyService.recordChange`; `POST /api/v1/audit-practice/engagements/{id}/file-assembly/changes`. Only a partner or manager on the engagement team records it; the date cannot be before assembly or in the future. The file assembly view now returns `changes`; the inspection summary rows return `changesAfterAssembly`.
- Front end: a "Added or changed after assembly" list and form on the file assembly section, an "Changed after assembly" column on the inspection summary and a CSV column.
- Tests: `FileAssemblyRulesTest` 6 pass (1 new); front end 2 new tests and the CSV expectation changed; 248 auditpractice and auditor-practice tests pass; `tsc` clean; tenant-scope test passes.
- Honest limits: the log is a record. It does not reopen the locked records, so what was added is described in text and kept where the firm keeps it. "Who made the change" is typed text, not a user. Not built: a second approver, and a link from a log entry to a document. Spring wiring not run here.

## 0643 — Access log: who opened workpapers and downloaded reports

From the industry scan (gap 7). Always on, but it only records; nothing is blocked or changed.

- Gap closed: the firm side kept no record of who opened a workpaper or downloaded a report (the scan found no read or access log).
- Migration `V1252`: `ap_access_log` (who, engagement, what, view or download, source SERVER or CLIENT, time), append-only by trigger. Re-runnable; checked twice on a scratch database, the bad type, action and source values and edit and delete are all refused.
- `AccessLogService`: `recordView` is called by `WorkpaperController.detail` after the workpaper is read, in its own transaction, and a failure to write is logged and swallowed so reading never breaks. The same person opening the same workpaper within 10 minutes is one entry. The row is only written when the engagement belongs to the firm. `recordExport` and `list` are firm-limited. Added to the tenant-scope test.
- Endpoints: `GET /api/v1/audit-practice/access-log?engagementId&limit` (manage or admin, newest first, capped at 500); `POST /api/v1/audit-practice/access-log/exports` (read permission; the time report needs manage, checked in the method).
- Front end: an access log panel on the engagement page (manage only) and a firm-wide one on the inspection tab; the engagement summary and time report CSV downloads report themselves.
- Tests: `AccessLogRulesTest` 2 pass; 5 new front-end tests; 253 auditpractice and auditor-practice tests pass; `tsc` clean.
- Honest limits: only workpaper opens are logged. The list views, other record types, and downloads other than these two CSVs are not. Downloads are built in the browser, so they are reported by the browser: someone who blocks the call, or who copies the screen, is not logged, and a log entry shows a download was made, not that the file was kept or shared. It is a firm-side log only; the business-side `auditor` module keeps its own trail. The endpoint-level behaviour (permission check, Spring wiring) was not run here; please run the Maven build and tests.

## 0644 — Engagement file export (zip)

From the industry scan (gap 8). A button the firm presses; nothing changes until then.

- Gap closed: the firm side had no way to take an engagement's records out as one file (only two summary CSVs).
- `ExportService` calls the services that already own each record type (engagement with team and history, profile, materiality, risks and risk history, misstatements, report, file assembly with changes, communications, irregularity matters, and every workpaper in full) and writes one JSON file per type into a zip with an `index.txt` first. Each part is therefore limited to the firm and the engagement by the service that owns it. If any part cannot be read or written, the whole export fails; a part is never left out silently. `ExportRules.safeName` keeps names safe inside the zip and unique.
- `GET /api/v1/audit-practice/engagements/{id}/export` (manage or admin only, because it includes irregularity matters). The download is written to the access log (`ENGAGEMENT_FILE`, source SERVER) after the zip is built and before it is returned; if that write fails, the file is not returned.
- Migration `V1253` widens the access log's allowed types. Re-runnable; checked on a scratch database after V1252.
- Front end: "Download engagement file (zip)" on the engagement page for managers, and the log words it.
- Tests: `ExportRulesTest` 2 pass; 3 new front-end tests; 256 auditpractice and auditor-practice tests pass; `tsc` clean; tenant-scope test passes.
- Honest limits: the zip itself was not built here (Spring and Jackson are not available in this workspace), so please open one from a real engagement and check the contents. JSON only: no PDF or Excel versions, and no checksum or signature over the zip. Evidence references are notes, not stored files (that is 0645). Everything is read in memory, so a very large engagement may be slow. The index states it is not proof of completeness.

## 0645 — Stored evidence files with a fingerprint and versions

From the industry scan (gap 9). Off until someone attaches a file; existing evidence notes are untouched.

- What was true: evidence was a name and free-text "where it is kept"; no file, hash or version was held.
- Migration `V1254`: `ap_evidence_files` (one row per version: name, type, size, SHA-256, storage key, who, when), unique per evidence item and version, append-only by trigger. The bytes go in the platform's shared `FileStorageService` (database by default). Also allows `EVIDENCE_FILE` in the access log. Re-runnable; run twice on a scratch database with the duplicate version, bad hash, zero size, empty name, missing evidence, edit, delete and evidence-delete cases all refused.
- `EvidenceFileRules` (10 MB limit, the platform's file-signature check on name against contents, SHA-256, integrity check, safe name); `EvidenceFileService` (upload as the next version, list, download that re-checks the hash and refuses a file that no longer matches); `EvidenceFileController` at `/engagements/{id}/evidence-files` (list: read; upload: manage; download: read, written to the access log before the file is released). Upload is refused once the engagement is no longer open for evidence (the same check as recording evidence).
- Changed an existing service: `PbcService.removeEvidence` refuses evidence that has stored files (otherwise the database would refuse with an unfriendly error). The engagement file export now includes `evidence-files.json` (names, versions, sizes, hashes; not the files).
- Front end: on each evidence row, a version list with the fingerprint, a download button, and "Attach a file" / "Attach a new version" for managers; the evidence-removal button is hidden once a file is stored.
- Tests: `EvidenceFileRulesTest` 4 pass; 7 new front-end tests; 263 auditpractice and auditor-practice tests pass; `tsc` clean; tenant-scope test passes.
- Honest limits: only PDF, PNG, JPEG, Word and Excel files are accepted (no CSV, text, zip or email files). There is no malware scan: the platform's scan hook sits in another module that this one may not depend on, so a scanner would have to be added deliberately. The database store is the platform's development default; moving to an object store is a platform change. The hash proves the file is unchanged since upload, not that it is genuine. A failed insert after the file is stored can leave an unreferenced stored file. The files are not in the export zip. Not run here: the Spring wiring, the multipart upload and the download endpoint; please test with a real upload.

## 0646 — Reminder emails for file assembly and retention

From the industry scan (follow-up to gaps 2 and 6). **Off by default**: nothing is sent unless `auditpractice.alerts.enabled=true`.

- What was true: the assembly deadline and retention warning only showed on screen, so nobody was told when a file went overdue.
- `AlertRules` (pure): an engagement with a report issued and no recorded assembly is "due soon" in its last 14 days and "overdue" after day 60; a retention date within 90 days, or already passed, is "retention ending". A reminder repeats at most weekly. The digest escapes all text. The retention-passed wording says nothing is deleted automatically.
- `AlertService`: a daily 07:30 (Africa/Johannesburg) sweep under the platform's `SchedulerLease` so only one instance runs it. It reads every firm's engagements (declined ones excluded), groups them by firm, and emails one digest per firm to its active FIRM_OWNER, FIRM_ADMINISTRATOR and MANAGING_PARTNER members, about that firm's own engagements only. It then records what it sent. A failure for one firm is logged and does not stop the others. `sweep(today)` is public for on-demand use.
- Migration `V1255`: `ap_alert_log` (firm, engagement, kind, date sent, recipient count). Re-runnable; the candidate, recipient and last-sent queries were run on a scratch database (a declined engagement, an inactive member and a draft report are ignored; bad kind and zero recipients refused).
- Not added to the tenant-scope test on purpose: the sweep is cross-firm by design, like the business-link services.
- Tests: `AlertRulesTest` 9 pass. No front-end change.
- Honest limits: email only, to firm-level roles; engagement partners and managers are not emailed unless they hold one of those roles. The reminder is sent once per week per item, not on a calendar the firm sets. Retention reminders only cover files already recorded as assembled. As elsewhere, the existing queries assume one issued report per engagement; this sweep uses the latest issued report. `EmailService.send` is the platform's own and its delivery was not run here. Irregularity deadlines are not part of this sweep yet. Please turn it on in a test environment first and check one digest.

## 0647 — Check that a shared finding points at one of the business's own external audit engagements

From the industry scan (follow-up). Small and behaviour-preserving for correct use.

- What was true: when Internal Audit shared a closed finding with the external auditors, the optional external engagement id was stored as given. Nothing checked that it was a real engagement of that business (a wrong or another business's id was accepted and stored).
- `InternalAuditService.shareFindingExternally` now looks the engagement up in `external_audit_engagements` for the business (tenant-limited) and refuses one that does not exist for it, or whose status is COMPLETED or ARCHIVED, with a 400 and a plain message. Leaving the engagement empty still works as before (shared with the business's auditors generally). The rule is in `ExternalShareRules` (pure).
- Changed an existing service I did not create: `InternalAuditService` gained a `JdbcTemplate` field (other internal-audit services already use one); no other change to it.
- Tests: `ExternalShareRulesTest` 4 pass. No front-end change.
- Honest limits: findings already shared with a bad id are not repaired or reported; this only checks new shares. The check is by table name from the internal-audit module (no Java dependency on the auditor module, so the module rules are unchanged). The service itself was not run here, so please run the Maven build; a unit test that constructs `InternalAuditService` by hand would need the extra argument (I found none).

## 0648 — Names beside "who did it" in the history views

From the industry scan (follow-up). Display only.

- What was true: engagement status history, misstatement history and management-letter point entries stored who did each step (a user id) but showed no name, so a reviewer could not see who acted.
- The three history queries now also return the person's name (a lookup on `users`, inside the same firm-limited statement): `EngagementService.HistoryRow.changedByName`, `MisstatementService.Event.byName`, `CommunicationService.Event.byName` (a new last field on each record; the only places that build them were updated). The screens show "· by Name". A missing name shows "by unknown user" so a gap is visible rather than silent.
- Tests: new `WhoDidIt.test.tsx` (2); the management-letter test updated to the new wording; 265 auditpractice and auditor-practice tests pass; `tsc` clean; tenant-scope test passes; the name lookup checked on a scratch database (a missing user gives an empty name).
- Honest limits: only these three views. The PBC and irregularity histories, workpaper notes and risk history still do not show names (the irregularity and PBC histories are not shown as lists on screen at all). Names are read as they are now, not as at the time of the action, and a user whose record is removed shows as unknown. No migration.

## 0649 — Edit a draft management letter's title, addressee and summary

From the industry scan (follow-up). Front end only; the endpoint already existed.

- What was true: `PUT /engagements/{id}/communications/{cid}` could change a draft's title, addressee and summary, but no screen used it, so a typo meant deleting the draft and starting again.
- "Edit draft" on each draft opens the three fields filled with the current values, with Save changes and Cancel. Save is disabled when the title or addressee is empty or over 200 characters (the server's own limits). The server still refuses an issued letter, so nothing issued can be edited, and the button only appears for drafts and for people who can manage.
- Tests: 2 new in `Communications.test.tsx`; 267 auditpractice and auditor-practice tests pass; `tsc` clean.
- Honest limits: the kind (management letter or governance communication) cannot be changed; start a new draft for that. There is no history of draft edits, only the issue date and later point events are recorded. No back-end change, so nothing new was run on the server.

## 0650 — Unresolved management letter points carry into the rolled-forward engagement

From the industry scan (follow-up). Happens only when an engagement is rolled forward and it had unresolved issued points.

- What was true: rolling an engagement forward copied the team, budget and engagement letter wording but dropped management letter points, so an open point from last year was easy to lose.
- `RollForwardService.roll` now reads the source engagement's communications through `CommunicationService`. For each ISSUED letter that still has points that are OPEN or RESPONDED, it creates one new DRAFT communication on the new engagement (same kind and addressee, titled "Open points carried forward from COM-0003 (title)") and adds each unresolved point to it, with the text starting "Carried forward from COM-0003 point 2: ". Resolved points are not carried. The issued originals are not touched. The roll-forward result lists "Open management letter points (N …)" under what was carried over, and the existing roll-forward screen already shows that list.
- Pure rules in `RollForwardRules` (`carriesForward`, `carriedMatter` kept within the 5 000 character limit, `carriedTitle` within 200).
- Tests: `RollForwardRulesTest` 5 pass (2 new). No front-end change, no migration.
- Honest limits: the new draft is a draft for the firm to review, edit (see 0649) and issue; it is not issued automatically, and management's earlier responses are not copied. Only issued letters are read, so points sitting in a draft that was never issued do not carry. A second roll-forward carries from the issued letters of its own source only. `RollForwardService` now depends on `CommunicationService`. The service was not run here (Spring is not available), so please roll one engagement forward that has an issued letter with an open point and check the new draft.

## 0651 — Security incident register

From the industry scan (follow-up; the POPIA gap). Empty until the firm records an incident.

- What was true: the firm side had nowhere to record a lost device, unauthorised access, malware or similar, or whether and when anyone was told.
- Migration `V1256`: `ap_security_incidents` (kind, description, date discovered, date it happened, whether personal information was involved, status, the dates the Information Regulator and the people affected were told, closing note) and `ap_security_incident_events`. Triggers: details and recorded dates cannot be changed or cleared, personal information can be assessed once (unknown to yes or no), status only moves forward, closing needs a note, nothing is deleted, the history is append-only. Re-runnable; run twice on a scratch database with every refusal and allowed step confirmed.
- `SecurityIncidentRules` (pure), `SecurityIncidentService`, `SecurityIncidentController` at `/api/v1/audit-practice/security-incidents` (list, record, assess, notified, status). Reading and writing both need manage or admin, because incidents are sensitive. References are SI-0001 and up. Added to the tenant-scope test.
- Deliberately no deadline and no legal conclusion: the register shows a plain prompt ("Personal information was involved and no notification is recorded. Decide with your adviser whether and when to notify.") and records the dates the firm chooses. The scan found no fixed reporting threshold, so none is invented.
- Front end: a "Security incidents" section on the Firm tab for managers, with the record form, the history with names, and the actions.
- Tests: `SecurityIncidentRulesTest` 5 pass; 6 new front-end tests; 273 auditpractice and auditor-practice tests pass; `tsc` clean; tenant-scope test passes.
- Honest limits: this is a record, not a notification tool: nothing is sent to the Information Regulator or anyone else. It does not link an incident to the platform's own security events or to a specific client's data, and a client is not told through it. Whether something must be reported, and the wording of any report, is for the firm and its adviser. Endpoint behaviour and the Spring wiring were not run here; please run the Maven build.

## 0652 — Ratios from the draft financial statements

From the industry scan (the ratio analysis gap). Read-only; shows only when the draft statements have a current year.

- What was true: the draft statements showed amounts but no ratios, so the usual first look at the numbers was done outside the product.
- `statementRatios` (front end, pure) works from the class totals the draft already returns, with no new data and no back-end change: profit margin, expenses as a share of income, return on assets, equity share of assets, liabilities to equity, and the change in income, expenses and profit or loss on the prior year (the change in a result is measured against the size of last year's, so a swing from a loss to a profit reads sensibly). A ratio is empty rather than a wrong number when there is nothing to divide by or no prior year.
- Shown under the statements as "Ratios from the draft", with a line saying they are prompts for questions, not conclusions, and a warning when the draft does not balance. Hovering a name shows how it is worked out.
- Tests: `Ratios.test.tsx` (4) and 1 new `Statements.test.tsx` test; 278 auditpractice and auditor-practice tests pass; `tsc` clean.
- Honest limits: no current ratio, quick ratio or working-capital figures, because those need the firm to say which statement lines are current and the layout is the firm's own; adding a "current" flag on a line would be a small follow-up if you want them. Ratios are only as good as the layout and the trial balance behind them. There are no benchmarks or "good or bad" flags and no trend over several years. Nothing is saved or exported (the CSV is unchanged).

## 0653 — Documentation set for External Audit and Auditor Practice (documents only)

No code, migration or behaviour change.

- Added `10` index, `11` architecture, `12` data model (generated), `13` API reference (generated, 311 routes: 254 firm side, 57 business side and portal (corrected in 0654; the first generator missed two)), `14` security and access, `15` workflows and states, `16` firm user guide, `17` business and auditor guide, `18` administration and operations, `19` testing and acceptance (with 17 manual scripts), `20` compliance position, `21` glossary, `22` known limits and risks (44 items), `23` developer guide.
- `docs/auditor/tools/` holds the generators for 12 and 13 (`mkdata.py`, `mkapi.py`, `endpoints.py`); re-running them reproduces the files exactly.
- `01-CURRENT-STATE.md` now carries a banner saying it is historical.
- Facts were taken from the code: routes and authorities from the controllers, statuses from the database checks, counts from the test folders, defaults from the rules classes. The statements that could not be checked (MFA, portal login limits, backups, the portal password reset) are listed as not verified, not as fine.
- Honest limits: the guides describe behaviour from the code and changelog, not from a click-through of the running screens; the manual scripts in 19 have not been run. Section names and button labels in 16 and 17 may differ slightly from the screen text. Legal and standards positions in 20 are planning labels and have not been reviewed by counsel.

## 0654 — POS audit documents; correction to the generated API reference

- Added `docs/pos/` (12 audit documents and a README) from a read-only audit of the POS module. No POS code or migration changed.
- **Correction:** the route generator in `docs/auditor/tools/endpoints.py` skipped methods whose annotations were written across lines or with a fully qualified `@PreAuthorize`. It missed two auditor-portal routes. Fixed; `13-API-REFERENCE.md` regenerated: 311 routes (254 firm, 57 business and portal). Counts now match a plain count of mapping annotations for `auditpractice`, `auditor` and `pos`.
