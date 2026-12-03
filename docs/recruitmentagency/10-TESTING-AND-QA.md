# Recruitment Agency: testing, QA and acceptance

## 1. Honest status

| Item | State at 3 December 2026 |
|---|---|
| Automated test classes | **83** under `platform/src/test/.../recruitmentagency` |
| Frontend type check | `npx tsc --noEmit -p .` passes |
| First real start-up | On 3 December 2026 the full project compiled (8,674 main and 1,944 test sources), Flyway applied V1069–V1080, and start-up stopped at Hibernate validation on two `SMALLINT` rating columns (fixed in patch 0345). Whether the application then starts and the screens work is **not yet confirmed** |
| Backend tests | **Not run since patch 0320.** The development environment had no Maven. Later work was checked by a scratch syntax scan with `javac`, by running pure rule classes by hand, and by reading. Expect a few compile or test failures on the first `mvn test`; patch 0339 is known to fix one compile error |
| Manual or browser testing | **None** of the screens added from Phase 3 onward have been clicked through |
| Load testing | None |
| Security testing | Reflection-based permission tests only; no penetration test |

**Do this first**: apply the patches in order, run `mvn test`, then run the acceptance script in section 5.

## 2. Test inventory (by kind)

### Pure rule tests (no Spring, no database)
`RecAgencyPlacementRulesTest`, `FeeRulesTest`, `PaymentRulesTest`, `CreditNoteRulesTest`, `RefundRulesTest`, `SubmissionRulesTest`, `ConsentRulesTest`, `AgreementRulesTest`, `ApplicationRulesTest`, `RecCandidateApplyRulesTest`, `RecCandidatePortalRulesTest`, `ErasureRulesTest`, `AdvertRulesTest`, `CandidateProfileRulesTest`, `QualificationsTest`, `SkillsTest`, `SkillSynonymsTest`, `SkillKeysTest`, `MatchMathTest`, `ReportMathTest`, `ClientScorecardMathTest`, `CvReaderTest`, `TempRulesTest`, `TimesheetTest`, `TempInvoiceTest`, `PublicHolidaysTest`, `InterviewRulesTest`, `InterviewInviteTest`, `InterviewReplyTest`, `InterviewResultRulesTest`, `AssessmentRulesTest`, `ClientFeedbackRulesTest`, `TimelineRulesTest`, `CsvTest`, `InvoiceCreditTest`, `CandidatePoolFilterTest`, `GuaranteeSchedulerTest`, `SubmissionGateTest`.

### Service tests (Mockito, services built by hand)
`ApplicationService`, `CandidatePortalService`, `ClientPlacementsService`, `ComplianceService`, `CreditNoteService`, `CvReadService`, `CvTextExtractor`, `FeedbackService`, `PortalFeedbackService`, `InterviewService`, `InterviewMailService`, `InterviewReminderScheduler`, `InterviewReplyService`, `InterviewSmsService`, `MatchingService`, `PortalTimesheetService`, `RefundService`, `ReportService`, `RequisitionBriefService`, `SavedSearchService`, `TempService`, `TempReportService`, `TimelineService`, `AssessmentService`, plus `RecruitmentAgencyHardeningTest` and `RecruitmentAgencyPortalPrivacyTest` (the audit's P0 findings and what portals may expose).

### Permission tests (reflection)
One per controller (`...ControllerPermissionsTest`): fail the build if an endpoint loses its `@PreAuthorize` or the wrong authority is named. Because constructors are built by hand in service tests, **adding a constructor dependency requires updating the matching test**.

### Not covered
- No integration test against PostgreSQL (repository queries, Flyway, `validate`).
- No controller test through MockMvc (security filter chain, JSON shapes).
- No frontend unit or end-to-end tests.
- Mail, SMS, evidence and ledger are mocked.

## 3. Risks that tests cannot catch yet

| Risk | Why | Check |
|---|---|---|
| HQL typos in repository `@Query` | Only validated at start-up | Start the app against a test database |
| Entity ↔ migration drift | `ddl-auto: validate` | Start the app; fix mismatches with a new migration |
| New columns on `reca_interviews` in V1077/V1079 | Entity fields added together with migrations | Same start-up check |
| `@PreUpdate` not firing for non-dirty entities (skill keys) | Hibernate behaviour met earlier | Explicit reindex is in place; test edit-then-search |
| Email/ICS rendering | Plain strings | Send a real invite to a test mailbox; check Outlook, Gmail and Apple calendar |
| SMS provider | Disabled by default | Enable in staging with a test number |
| PDF schedule layout | HTML to PDF | Open one |

## 4. Environments and data for testing

| Need | How |
|---|---|
| Two tenants | To test isolation: tenant A must not see tenant B's candidate by id (expect 404) |
| Users | Admin, manager, read-only, billing-only; a client portal user per client; a candidate portal user |
| Accounting | Chart with 1100, 4000, 2100; one bank account |
| Mail | A test SMTP inbox (for example MailHog) |
| SMS | `sms.enabled=false` (log only), then true with a test number |

## 5. Acceptance script (UAT)

Run in order; each step lists the expected result. Tick them off.

### A. Setup
1. Fill Agency settings; set `app.frontend.url`. **Expect** saved, email shown.
2. Add a client, a contact, an agreement; activate; upload a signed copy. **Expect** agreement "in force" and the file opens.

### B. Roles
3. Create a role with the words "young energetic male" in the description. **Expect** blocking/warning flags with reasons; save refused until the confirm tick; confirmer stored.
4. Fix the wording and save. **Expect** completeness shown; advert text includes the registration number and no client name.
5. Switch "Candidates see this role" on with text. **Expect** role listed for invited candidates only.

### C. Candidates and consent
6. Add a candidate with an email; record consent. **Expect** consent valid; withdrawing needs a reason.
7. Upload a PDF CV, press **Read CV for details**. **Expect** suggestions with tick boxes; nothing saved until Review and apply; CV access trail shows the opening.
8. Upload a scanned image-only PDF. **Expect** a plain "cannot read" message.
9. Candidate pool filter by skill "Java". **Expect** "Java 17" found, "JavaScript" not.

### D. Pipeline
10. Add the candidate to the role from **Best matches**. **Expect** score with reasons.
11. Screen (score 3), shortlist, **Submit** with consent settings **on** and consent missing. **Expect** `CONSENT_REQUIRED`; add consent and retry: placement created with evidence (consent, agreement, CV).
12. Move to client review → interview → offered; **Mark placed** with a salary. **Expect** fee % and source stored; a second Mark placed is refused.

### E. Billing
13. Create the invoice; send; record a payment with a bank account; press twice. **Expect** one payment; journal posted.
14. Try to overpay. **Expect** refused.
15. Issue a partial credit note. **Expect** balance reduced, reverse journal.
16. Fail the guarantee; open replacement search. **Expect** replacement role; placing someone there yields no fee and no invoice.

### F. Interviews
17. Book an interview with the invite tick. **Expect** email with `.ics` and a **Confirm or decline** button; log entry.
18. Book an overlapping interview for the same candidate. **Expect** saved with a clash warning.
19. Open the link; do not press a button. **Expect** nothing changes. Press Decline. **Expect** agency email, interview shows "cannot make it", log entry.
20. Move the interview. **Expect** answer cleared; new-time email replaces the calendar entry.
21. Mark done; record a result with criteria. **Expect** average shown; a cancelled interview refuses a result.
22. Press **Send text** with `sms.enabled=false`. **Expect** logged only and a message-log entry.

### G. Assessments, feedback, history
23. Record an assessment with a file; mark fail. **Expect** no stage change; file opens; edit works; no delete button.
24. In the client portal give feedback "Not for us" with no comment. **Expect** refused; with a comment saved and the agency emailed.
25. Record recruiter feedback on the same candidate. **Expect** both listed with sources.
26. Open **History**. **Expect** all of the above events newest first; filters work.

### H. Temps
27. Create an assignment (pay 100, bill 150, Sunday and holiday multipliers). **Expect** bill below pay refused.
28. Capture a week with Sunday hours and a ticked holiday, submit. **Expect** estimate shown; client portal lists the week.
29. As the client, dispute with a comment. **Expect** agency cannot approve; send back, correct, resubmit clears the answer.
30. Client confirms; approve as billing staff. **Expect** amounts frozen; changing rates later does not change them.
31. Invoice the client. **Expect** one draft invoice with all approved weeks; weeks drop out of "ready to bill"; PDF schedule opens.
32. Payroll export for the week. **Expect** CSV with gross pay; a name starting with `=` is shown safely.

### I. Portals and privacy
33. Invite the candidate to the portal; register with a different email. **Expect** refused.
34. Candidate edits their details, withdraws consent, applies to the shown role, withdraws the application, downloads data. **Expect** each recorded; the role never shows the client or salary.
35. Candidate requests erasure. Agency tries to erase while an application is open. **Expect** blocked; close it and erase: details, CV, notes, ratings cleared; invoice row shows "Erased candidate".
36. Client A's portal user opens client B's id. **Expect** not found/forbidden.
37. As a read-only user, try to POST. **Expect** 403.

### J. Reports and dashboard
38. Dashboard "Needs your attention" shows items from the steps above. Reports total match the invoices. CSV opens in Excel without formula execution.

## 6. Regression packs

| When you change… | Re-run |
|---|---|
| Fee, payment, credit, refund rules | Steps 11–16 and the `RecAgency{Fee,Payment,CreditNote,Refund}RulesTest` |
| Consent, agreement, submission | Steps 6, 11, 33–35 |
| Temp rules or holidays | Steps 27–32 and `TempRulesTest`, `PublicHolidaysTest`, `TimesheetTest` |
| Interview emails | Steps 17–22 with a real mailbox |
| Any controller | Its `PermissionsTest` and step 37 |
| Any migration | App start-up (validate) on a copy of production data |

## 7. Definition of done for a change to this module

Rules in a pure class with tests; service test updated; permission test updated; tenant scoping verified; erasure behaviour decided; changelog phase added; this documentation set updated (API and data dictionary regenerate from code, see `README.md`).
