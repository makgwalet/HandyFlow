# 15 — Workflows and states

Statuses are copied from the database `CHECK` constraints. A move listed as "forward only" is enforced in a `*Rules` class and, where marked (DB), by a trigger as well.

## Firm side

### Engagement
`PROPOSAL → ACCEPTANCE_PENDING → ACCEPTED (or DECLINED) → PLANNING → FIELDWORK → REVIEW → REPORTING → COMPLETED → ARCHIVED`

- Acceptance record: PENDING, APPROVED, DECLINED, with a risk rating LOW, MEDIUM, HIGH.
- Independence declaration per team member: INDEPENDENT or THREAT; a threat is resolved by ACCEPTED_WITH_SAFEGUARDS or REMOVE_FROM_TEAM.
- Once **COMPLETED** the team is locked and changing panels hide their actions. Changes after file assembly are recorded in the post-assembly change log (0642), which describes them in text and does not reopen locked records.
- **Roll-forward** (0581) copies an engagement to the next period. Unresolved points of an issued management letter carry into a new DRAFT letter (0650).
- Methodology: a starting engagement pins the version published at that time.

### Engagement letter
`DRAFT → ISSUED → SIGNED`, or `SUPERSEDED` by a new version. Release to client is possible once ISSUED or SIGNED.

### PBC (client request list) item
`REQUESTED → RECEIVED → ACCEPTED`, or `RETURNED` (sent back), or `NOT_AVAILABLE`. Source CLIENT, FIRM or THIRD_PARTY. If bridged to a linked business, the company answers in its evidence requests inbox and the firm approves or sends back there; the firm's PBC status is **not** changed automatically.

### Evidence file
Upload creates the next version of an evidence record's file. Evidence that has stored files cannot be removed.

### Workpaper
`DRAFT → PREPARED → REVIEWED → LOCKED`. Review notes: `OPEN → ANSWERED → CLEARED`. A locked workpaper's tie-outs are protected.

### Confirmation
`DRAFT → SENT → REPLIED`, or `NO_REPLY`, or `CANCELLED`. Types BANK, DEBTOR, CREDITOR, LEGAL, OTHER. A link can be made for SENT or NO_REPLY. Link states `ACTIVE → ANSWERED` or `REVOKED`. The answer review `PENDING → ACCEPTED` or `DISMISSED` (once, with a reason to dismiss). Accepting writes the reply through the normal rules as received from the other party. It is never applied automatically.

### Misstatement
`IDENTIFIED → ADJUSTED` or `UNADJUSTED`, and reopening. Kinds FACTUAL, JUDGMENTAL, PROJECTED. Resolved items change only by reopening, history kept.

### Representation letter
`DRAFT → REQUESTED → RECEIVED` or `DECLINED`, and `SUPERSEDED`.

### Quality review (engagement quality review)
Points `OPEN → ANSWERED → CLEARED`, with sign-offs. The system does not decide whether a review is required.

### Report
`DRAFT → APPROVED → ISSUED`, later `SUPERSEDED`. The firm writes all wording. Releasable once ISSUED.

### File assembly
Recorded as ASSEMBLED, with a later EXTENDED action for a changed date. Sets a due date and a retention date (the firm chooses). **Nothing is archived, moved or deleted** by it. Reminder emails are off by default.

### Management letter and governance communication
Kinds MANAGEMENT_LETTER or GOVERNANCE_COMMUNICATION. `DRAFT → ISSUED`. Draft title, addressee and summary are editable (0649); kind is not. Points: category CONTROL_DEFICIENCY, AUDIT_MATTER, OTHER; severity HIGH, MEDIUM, LOW; point status `OPEN → RESPONDED → RESOLVED`, reopening allowed; every response is a recorded event.

### Irregularity (reportable irregularity or NOCLAR)
Category REPORTABLE_IRREGULARITY or NOCLAR. `ASSESSING → NOT_REPORTABLE` or `REPORTED → CLOSED`. A record only. No email or filing is sent. Dates are the firm's, not computed.

### Security incident
`ASSESSING → CONTAINED → CLOSED` (forward only, DB). Closing needs a note. Personal information is assessed once: UNKNOWN to YES or NO (DB). Details and dates cannot change (DB). References `SI-0001…`.

### Firm quality management
Risks, responses and checks are ACTIVE or RETIRED. Check result NO_ISSUES or ISSUES_NOTED. Deficiency `OPEN → REMEDIATING → CLOSED`. Every change writes history.

### Client link
`PENDING → ACTIVE → ENDED`, or cancelled while pending. Either side can end (reason needed). Events INVITED, ACCEPTED, ENDED, CANCELLED, VIEWED. Two ways in: the firm makes a code (7 days, once) or the business starts the invite (0619, status PENDING, USED, CANCELLED). An expired access date shows as expired but is not ended in the database.

### Release to client
Immutable snapshot of an issued engagement letter, a requested representation letter, or an issued report. Once per document version. Sent only to a business with an active, unexpired link that allows documents. The business can acknowledge receipt (not a signature) and can stop documents per link.

### Group and joint audit
Components have history. Joint audit has firms, allocations by basis (BUSINESS_UNIT, LOCATION, ACCOUNT, OTHER), cross-reviews at stage PLANNING, EXECUTION or COMPLETION by method WORKING_PAPER_REVIEW or INQUIRY_ONLY, and differences `OPEN → RESOLVED` or `UNRESOLVED`. Records only; no consolidation.

## Business side

### Auditor grant
`PENDING → ACTIVE → REVOKED`, with expiry. Re-dating (1 to 366 days from now) and resend are allowed before revoke.

### External audit engagement (the business's own)
`PLANNED → ACTIVE → COMPLETED → ARCHIVED`. Auditor access works only while ACTIVE.

### Evidence request (`ER-0001` per business)
`OPEN → SUBMITTED → APPROVED`. The business can instead mark it `NOT_AVAILABLE`, which the auditor accepts as `CLOSED_NOT_AVAILABLE`. The auditor can send either answer back, which returns the request to `OPEN` and counts the rejection. `CANCELLED` ends it. Files can be sent only while it is OPEN. Raised by STAFF or AUDITOR, priority LOW, MEDIUM, HIGH. Each answer is a round (SUBMISSION or NOT_AVAILABLE) that is decided APPROVED or REJECTED. Comments carry the author kind.

### Query or review note
Kinds QUERY or REVIEW_NOTE about a journal entry, invoice, bill, payment, evidence, evidence request, account or other. `OPEN → ANSWERED → RESOLVED`, or `WITHDRAWN`. Messages are QUESTION, ANSWER, FOLLOW_UP, RESOLUTION, WITHDRAWAL.

### Share
Live or withdrawn, for item type EVIDENCE, CONTROL_EXCEPTION or FINDING, optionally limited to one engagement.

## Cross-side flows

1. **Link**: firm makes a code (or business starts an invite) → business enters or accepts it with access days and a scope note → ACTIVE. Nothing is shared yet.
2. **Read what the business shared**: the firm opens the client's shared items. Each read re-checks that the link is active and unexpired.
3. **Request bridge**: firm sends a PBC item → appears in the business's requests inbox → business answers → firm reads the files, approves or sends back.
4. **Release**: firm releases an issued document → business sees it under "From your auditors" and may acknowledge.
5. **Confirmation answer**: firm makes a link (and may email it) → other party answers → firm accepts or sets aside.
