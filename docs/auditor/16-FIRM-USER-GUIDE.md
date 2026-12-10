# 16 — Auditor Practice: user guide for the audit firm

Menu: **Auditor Practice** (`/auditor-practice`). Sections: Engagements, Clients, Methodology, Quality, Inspection summary, Firm profile. What you see depends on your permission (14 §2). Buttons that change data are hidden from read-only users and from a completed engagement.

Everything the product writes for you is **a record, not advice**. The firm writes its own letters, reports, checklists and methodology. Standards and legal names in screens are labels the firm chose. See 20.

## 1. First-time set-up (firm administrator)

1. **Firm profile** → enter name, registration and contact details, and offices. Needs `AUDITPRACTICE_ADMIN`.
2. **Staff**: add each person as a member with one of the 16 firm roles. Remember the role is a label; permissions are given in the user's normal HandyFlow roles (see 18).
3. **Methodology**: create templates and procedures, then **publish** a version. Published versions are frozen. There are starter drafts (0626) you can copy and rewrite; they carry no standard wording.
4. **Quality** → firm quality management register: risks, responses, checks, deficiencies. Optional.
5. **Clients**: add each client, its legal entities (company, trust, NPO, partnership, sole proprietor, other), group structure and contacts. The **client profile** records public-interest flag, reporting framework label, year-end, first-year engagement and previous auditor. The **import assistant** (0614) loads a CSV export from an accounting package; you confirm the column mapping. Excel files must be saved as CSV first.

## 2. Running an engagement, in order

| Step | Where | What to do | Notes |
|---|---|---|---|
| 1 | Engagements → New | Choose client, entity, type (audit, review, agreed-upon procedures, other assurance) and period | Period end cannot be before start |
| 2 | Acceptance | Record the acceptance decision with a risk rating | PENDING, APPROVED or DECLINED |
| 3 | Team and independence | Add team with a team role. Each member declares INDEPENDENT or THREAT; resolve a threat with safeguards or removal | A partner or manager on the team is what the system looks for in sign-offs |
| 4 | Engagement letter, budget, time | Write the letter (DRAFT → ISSUED → SIGNED, new version supersedes), set a budget, log time | Time report with CSV (0641) |
| 5 | Planning | Materiality (benchmark, percentage, amount, your reasons), risk assessment with history (inherent and control risk, suggested and final level), audit programme steps, account map | The system suggests nothing statistical |
| 6 | Evidence | Client request list (PBC): add items, mark received, accepted, returned or not available. Upload stored files to an evidence record: PDF, PNG, JPEG, Word, Excel, up to 10 MB, each upload a new version with a fingerprint | A record with stored files cannot be removed |
| 7 | Fieldwork | Workpapers and review notes; samples (judgmental, random, systematic, monetary-unit, high-value, stratified); trial balance snapshot and lead schedule; flux review; journal testing (including whole-listing analysis); confirmations; tick marks and tie-outs | Selections only; no confidence level, no projection |
| 8 | Findings | Misstatement register, representation letters, going-concern and subsequent-events checklists, irregularity register, management letters | Letters: the firm writes everything |
| 9 | Review | Engagement quality review points and sign-offs | The system does not decide whether a review is required |
| 10 | Report | Draft, approve, issue the report | You write the wording; issued reports are never edited |
| 11 | File assembly | Record assembly, set due date and retention date | Records only; deletes nothing |
| 12 | Complete | Set status Completed. The team locks | Later changes go in the post-assembly change log |
| 13 | Roll forward | Create next period's engagement from this one | Unresolved management letter points carry into a new DRAFT letter |

### Status changes
The engagement moves forward through: Proposal, Acceptance pending, Accepted (or Declined), Planning, Fieldwork, Review, Reporting, Completed, Archived. Each change is recorded with your name and the time.

## 3. Task guides

### Link a client to its own HandyFlow business (0612, 0619)
1. Client page → **Link to the client's HandyFlow business** → create. The one-time code is shown **once** and works for 7 days, once.
2. Give the code to the client. They enter it under External Audit → Auditors & audit firm (see 17), choose how many days of access (1 to 366, default 90) and an optional scope note, then accept.
3. Or the **business starts it** and you accept (0619).
4. Check the business name before linking: a code is not tied to one client.
5. You can cancel a pending code, or end an active link with a reason. The business can end it too.

A link by itself shares nothing.

### Read what a linked client has shared (0613)
Client → **Shared**. You see items the business shared (evidence, control exceptions, findings it marked shared), read-only, only while the link is active and not expired. Opening is counted (view count, last view).

### Send the client a request through its own inbox (0621)
Engagement → request list → pick an item → **Send to client**. It appears in the company's evidence requests. You then read the files sent, approve, send back with a reason, or add comments. Your PBC status is not changed for you.

### Send issued documents to the client (0620)
Engagement → **Send to the client**. Possible: engagement letter (issued or signed), representation letter (requested), audit report (issued). One release per document version. It goes only to a linked business with an active link that allows documents. Not releasable: workpapers, the firm's file, misstatement schedules and draft statements. The business can acknowledge receipt (that is **not** a signature).

### Ask a third party to confirm (0622, 0625)
1. Confirmations → add a confirmation (bank, debtor, creditor, legal, other) and mark it Sent.
2. **Make a link** (1 to 90 days, default 30). The address is shown once. Optionally show the books amount. You can email it (0625) or send it yourself.
3. When they answer, review the answer: **Accept** (writes it into the register as a direct reply) or **Set aside** (needs a reason; the answer stays on file).
4. The link can be revoked. After 10 wrong codes in an hour no one in your firm can use a code for an hour (0623).

### Draft financial statements and ratios (0615, 0616, 0652)
1. Import or snapshot a trial balance.
2. Map accounts to statement lines (the layout is yours). Optionally add a taxonomy element note per line.
3. The draft shows under the statements with simple ratios: profit margin, expenses as a share of income, return on assets, equity share of assets, liabilities to equity, and the change in income, expenses and profit or loss on the prior year. Each shows how it is worked out. **No current ratio**, because only you know which lines are current.
4. A draft is **not stored** and is not a signed statement. There is no iXBRL or CIPC filing.

### Management letters and communications (0640, 0649, 0650)
Engagement → Communications → new management letter or governance communication → add points (category, severity) → edit the draft title, addressee and summary → issue. After issue, management responses and resolutions are recorded as events. When you roll the engagement forward, unresolved points come across as a new draft.

### Irregularities (0639)
Record the matter, assess it (ASSESSING, NOT_REPORTABLE, REPORTED, CLOSED) and note the dates **you** decide. The system sends nothing and computes no deadline.

### Export an engagement (0644)
Engagement → **Export** (manage). A zip of JSON per record type and an `index.txt`. If any part fails the whole export fails. The download is logged before it is returned. It is not proof of completeness, has no signature or checksum over the zip, and for a very large engagement may be slow.

### Access log (0643)
Engagement page (manage only) and Inspection summary show who opened workpapers, downloaded files and CSVs. Only the listed actions are logged.

### Security incidents (0651)
Firm profile area → **Security incidents** (manage). Record kind, description, dates, whether personal information was involved (assess once), and when you chose to tell the Information Regulator or affected people. The screen shows a plain prompt and no legal conclusion. It sends nothing.

### Time and budget report (0641)
Reports the hours and budget by engagement with a CSV. The CSV download is reported to the access log by your browser.

### Firm quality and inspection (0604, 0605, 0607, 0609)
Quality register; inspection summary (counts only, nothing scored); firm trends month by month (counts by the month recorded); transparency report (the firm writes everything and decides whether it must publish; publishing records a date and posts nowhere).

### Group and joint audits (0606, 0624)
Components with instructions and history; joint audits with firms, allocations, cross-reviews and differences. Records only: no consolidation and no sharing with component auditors.

## 4. Reminder emails (0646)
Off by default. When the administrator turns them on, a digest of files near their assembly deadline, overdue, or near the end of retention goes weekly at most to FIRM_OWNER, FIRM_ADMINISTRATOR and MANAGING_PARTNER members. Deletion never happens automatically.

## 5. What this module will not do
It will not tell you which standard applies, write your wording, decide required reviews, conclude on going concern, give a sample size or confidence level, file anything, or send anything to a regulator. It never edits an approved, signed, issued or locked record in place.
