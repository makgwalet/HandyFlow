# 22 — Known limits and risks

Every limit stated in a patch (04) and in the audits (01, 06), in one list. Severity: **H** could harm a client, a firm or data if ignored; **M** a real gap with a workaround; **L** a convenience.

## A. Security and access

| ID | Limit | Sev | Workaround or next step |
|---|---|---|---|
| L-01 | No endpoint test acts as a user of another tenant (finding F7). The scope test checks SQL text only | H | Run acceptance M17 now; add MockMvc tests |
| L-02 | MFA for firm staff and portal users not verified (open decision) | H | Platform setting or decision 03 |
| L-03 | Portal login rate limit, lockout, token lifetime not verified | M | Verify on the platform |
| L-04 | Role `READ_ONLY_INSPECTOR` restricts nothing | M | Give `AUDITPRACTICE_READ` only |
| L-05 | No malware scan on stored evidence files | H | Deliberate add-on; platform scan hook not usable from the firm module |
| L-06 | The access log covers workpaper opens, engagement export, stored file opens and two CSVs only; browser-reported downloads can be blocked | M | Extend to more views if inspection needs it |
| L-07 | Client link and confirmation limits are per tenant: one user's mistakes pause colleagues for up to an hour | L | Per-user limiter later |
| L-08 | Expired client link access shows expired but is not ended in the database | L | Review quarterly |
| L-09 | The portal shares `PortalUser` with every other portal, keyed by email (F6) | M | Decide on a dedicated store |
| L-10 | Backup, restore and encryption at rest not verified for these tables | H | Platform checks |
| L-11 | No documented password reset for the auditor portal | M | Check the platform's portal flows |

## B. Data and records

| ID | Limit | Sev | Note |
|---|---|---|---|
| L-12 | Existing queries assume one issued report per engagement | M | Second issued report may confuse the file and the reminder sweep (uses the latest) |
| L-13 | "Who" is typed text on the post-assembly change log, not a user | L | |
| L-14 | Names beside ids only in engagement, misstatement and communication histories. Others (workpaper notes, risk, PBC, irregularity) show none | L | Names read as now |
| L-15 | Evidence file store defaults to the database | M | Production storage choice |
| L-16 | Evidence file types limited to PDF, PNG, JPEG, Word, Excel; 10 MB | L | |
| L-17 | A failed insert after the file is stored may leave an orphan stored file | L | Housekeeping job not built |
| L-18 | Whole engagement export is built in memory; no checksum or signature on the zip; JSON only | M | Very large engagements may be slow |
| L-19 | No archiving, deletion or retention enforcement | M | Warnings only |
| L-20 | Existing shares and findings with a bad engagement id are not repaired | L | They fail closed |
| L-21 | Roll-forward carries only issued letters' unresolved points, not management responses | L | |
| L-22 | Release acknowledgement is not a signature; no e-signature | M | Needs provider decision |

## C. Audit content

| ID | Limit | Sev |
|---|---|---|
| L-23 | No standards claim anywhere; wording is the firm's | H if misunderstood |
| L-24 | Sample selections make no statistical claim; zero and negative items tested separately by the firm | M |
| L-25 | Misstatements, checklists, representations, reports, quality items do not gate each other (for example report approval does not require the review sign-off) | M |
| L-26 | The system does not decide whether a quality review is required or whether a transparency report must be published | M |
| L-27 | Draft statements: no notes, policies, directors' report, disclosures, cash flow; no iXBRL or CIPC filing; not stored | M |
| L-28 | No current, quick or working-capital ratios (need a "current" flag per line) | L |
| L-29 | Group audit: records only, no consolidation, no component-auditor portal | M |
| L-30 | Tick marks only on tie-outs, not on workpaper lines or samples | L |
| L-31 | Accounting package import is not tested against real Sage, Xero or QuickBooks files; Excel must be saved as CSV | M |
| L-32 | Confirmation links carry no attachments and no reminders; link proves possession only | M |
| L-33 | An irregularity matter is tied to one engagement; nothing is sent to a regulator | M |
| L-34 | Security incident register sends nothing, states no deadline | M |

## D. Cross-side behaviour

| ID | Limit | Sev |
|---|---|---|
| L-35 | The business's shares screen shares with every auditor of the business unless limited to an engagement | M |
| L-36 | Files can be shared only through the control exception they are attached to | L |
| L-37 | A link shares nothing by itself and the firm cannot see the business's name until later steps | L |
| L-38 | The firm's PBC status is not updated automatically when the company replies | L |
| L-39 | The `auditor` module cannot use `FeatureGuard`; entitlement is by permission and link | M |
| L-40 | Reminder emails go to firm-level roles only; engagement partners and managers are not emailed unless they hold one | L |

## E. Quality of the work itself

| ID | Limit |
|---|---|
| L-41 | Spring wiring of patches 0637 to 0652 was proven only by start-up and by the unit and structure tests, not by endpoint tests |
| L-42 | The six unrelated failures in the full build are not fixed here |
| L-43 | Market and industry scans are from vendor pages and trade press; prices not checked |
| L-44 | Manual checks in 19 §5 had not been run at the time of writing |

## F. Risk register (summary)

| Risk | Likelihood | Impact | Mitigation now | Owner |
|---|---|---|---|---|
| Cross-tenant data exposure from a missed check | Low | Severe | Scope test, engagement ownership checks, M17 | Developer |
| Misuse of a record as advice | Medium | High | Wording in screens, 20 | Firm |
| Evidence file contains malware | Medium | High | None built | Platform |
| Access to auditor outlives need | Medium | Medium | Expiry, revoke, quarterly review | Business admin |
| Retention not applied | Medium | Medium | Warnings and reminders | Firm |
| Reliance on unfinished content tools | Medium | Medium | Firm writes all text | Firm |
