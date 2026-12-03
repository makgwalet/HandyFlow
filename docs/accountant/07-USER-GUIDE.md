# Accountant: user guide

For the people who use the module every day. It is organised by what you are trying to do. Each task says which permission you need; if a button is missing, you do not hold it, and an administrator can check your role.

Screens named below are in the **Accountant** module's left-hand menu, in four groups: **Overview**, **Clients**, **Work & billing** and **Records**.

Contents: [1 First-time setup](#1-first-time-setup) · [2 Clients](#2-clients) · [3 A client's workspace](#3-a-clients-workspace) · [4 Compliance and deadlines](#4-compliance-and-deadlines) · [5 Work and billing](#5-work-and-billing) · [6 The client's books](#6-the-clients-books) · [7 FICA, risk and rules](#7-fica-risk-and-rules) · [8 Practice management](#8-practice-management) · [9 Walk-through checklist after a release](#9-walk-through-checklist-after-a-release) · [10 Messages you may see](#10-messages-you-may-see) · [11 The client portal](#11-the-client-portal)

---

## 1. First-time setup

A new practice completes the **practice profile** first. Until it exists a banner reads "Set up your practice profile first" with a **Set up now** button; afterwards the same dialog is the **Practice settings** button. You need `ACCOUNTANT_PRACTICE_MANAGE`.

| Field | Notes |
|---|---|
| Firm name, practice number, contact email and phone | Appear on fee notes and letters |
| VAT number | Ten digits starting with 4. Needed for tax invoices (section 5.6) |
| Default hourly rate | Used for new time entries |
| Year-end month | The practice's own and the default for new clients |
| Address | Street, suburb, city, province, postal code |

Then, in this order:

1. **Roles**: ask an administrator to build roles from [ROLE-TEMPLATES.md](ROLE-TEMPLATES.md). Without `ACCOUNTANT_ALL_CLIENTS` a person sees only the clients assigned to them.
2. **Clients**: add them (section 2.1).
3. **Assign staff** to each client (section 2.3).
4. **Decide** whether the practice is an accountable institution, who the compliance officer is, and whether it is VAT registered. These three choices switch on or unlock other features (sections 7.4, 7.5 and 5.6). Nothing breaks if you leave them for later.

---

## 2. Clients

**Menu: Clients > Clients.**

### 2.1 Add or change a client (`ACCOUNTANT_CLIENT_WRITE`)

Choose the **entity type** (individual, sole proprietor, company, close corporation, trust, NPO, partnership, trader, artist, foreign entity, other). The type decides which documents the checklist expects and which risk factors apply, so pick the right one. Enter the trading name, tax and VAT references, financial year-end and VAT category.

A client **cannot be archived while fee notes are outstanding**. Settle or write them off first.

### 2.2 Find clients

The list filters by group and by branch (the branch filter appears once a branch exists), and shows each client's group as a badge. You see only the clients you may see.

### 2.3 Assign staff (`ACCOUNTANT_ASSIGN`)

Open the client and add the staff member. A person with `ACCOUNTANT_ALL_CLIENTS` sees every client without assignment; everyone else needs one.

### 2.4 Client groups

**Menu: Clients > Client groups.** A group ties together a family, a holding structure, or a person with their company and trust. A client is in one group. Each group shows its members, how many have FICA incomplete and how many deadlines are overdue (`ACCOUNTANT_CLIENT_READ` to view, `ACCOUNTANT_CLIENT_WRITE` to change). A group can be deleted only when empty.

**Group statement**: every unpaid fee note of every member you can see, with subtotals per client and ageing, and a **Print** button. It needs `ACCOUNTANT_FINANCE_READ`. It is a **view**, not a new invoice: each fee note stays with its own client. If some members are hidden from you the statement says so, because it is then not the full balance.

### 2.5 Branches

**Menu: Clients > Branches.** A branch is an office. Each shows its client count, how many have FICA incomplete and how many deadlines are overdue. Create, rename, switch off and delete need `ACCOUNTANT_PRACTICE_MANAGE`; moving a client needs `ACCOUNTANT_CLIENT_WRITE`. A branch can be deleted only when empty (including clients you cannot see). **A branch does not limit who can see a client.** A single-office practice can ignore this screen.

---

## 3. A client's workspace

Open a client to see its workspace, a stack of panels. Each shows only if you hold its permission.

| Panel | What it is for | Permission |
|---|---|---|
| **Lifecycle** | The client's stage and what is missing before it can move | read `CLIENT_READ`, move `CLIENT_WRITE` |
| **FICA risk profile** | Business type, country, source of funds, PEP checks, suggested rating | `FICA_PROFILE_READ` / `_WRITE` |
| **Document checklist** | What this client's documents should be, and what has arrived | `CLIENT_READ`, request `CLIENT_WRITE` |
| **Financial year sign-off** | Prepare, review, sign off a year | `ENGAGEMENT_WRITE`, `SIGNOFF` |
| **Letters** | Engagement letters | `ENGAGEMENT_WRITE` |
| **Ownership and directors** | Who holds, directs or benefits from the client | read `CLIENT_READ`, change `CLIENT_WRITE` |
| **Tax invoices and credit notes** | Shown only when the feature is on, or the client already has some | `FINANCE_READ`, issue `TAX_INVOICE_ISSUE` |

### 3.1 Lifecycle (`ACCOUNTANT_CLIENT_WRITE` to move)

Stages: **Onboarding, Active, Paused, Offboarding, Closed**. The panel lists what is missing before a move:

- Going **live** from onboarding needs FICA complete and an accepted engagement letter.
- **Closing** needs no unbilled time, no unpaid fee notes, no open tax deadlines and no open document requests.
- Every move needs a **reason of at least 10 characters**, except starting onboarding and finishing a clean onboarding.
- If the client is not ready, only a partner (`ACCOUNTANT_SIGNOFF`) can move it anyway, with a reason; the override and what was outstanding are recorded.

Closing a client hides it from active lists, deadlines, attention and billing runs. Moving it back to Active reactivates it. **Pausing does not yet stop reminders or recurring runs.**

### 3.2 Document checklist

Choose the financial year (it defaults to the latest that has ended). Each line is **Received**, **Requested** or **Missing**. A line is Received when a workpaper file or a completed request matches by keyword; **the system does not read inside documents**, so a mis-named file will show as Missing. Use the button to create a request for everything missing, with an optional due date; the client is emailed like any other request. The lists are a starting point, not advice: adjust to the client.

### 3.3 Ownership and directors

Add a shareholder, director, trustee, beneficiary, member or partner. The holder is another client of the practice or a person (**name only; do not enter ID numbers**). Shareholders, members and partners need a percentage and a kind's holdings cannot exceed 100%. The panel shows how much of the shareholding is unaccounted for. This does not verify ownership with CIPC and does not replace the beneficial-ownership document FICA needs.

### 3.4 Financial year sign-off

A year moves **Open, Prepared, Reviewed, Signed off**. The person who prepares cannot review; the person who prepares cannot sign off (unless nobody else holds the sign-off permission, in which case it is allowed and logged). Sign-off needs every journal in the year to be posted or reversed. A signed-off year takes no more journals. Only a partner can reopen it, with a reason of 10 to 500 characters.

---

## 4. Compliance and deadlines

**Menu: Clients > Compliance.**

- **Generate** deadlines for one client or all (`ACCOUNTANT_TAX_WRITE`): VAT201, EMP201, EMP501, ITR12, ITR14, IRP6 and CIPC return, adjusted off weekends and holidays.
- **Record a filing** when it is done. Nothing is sent to SARS; this only records it.
- Reminders are emailed to the practice at **30, 7 and 1 days** before a due date, and before a TCS PIN or a FICA document expires.
- **The built-in deadline rules have not been approved by a tax practitioner.** Treat the dates as a helper and confirm them against SARS. See section 7.5 for how approval will be recorded.

**Document requests** (from a client's workspace): ask a client for documents with a due date. The client sees the request on the portal and in email. Mark it complete when received. Requests completed late are counted on the Needs attention screen.

---

## 5. Work and billing

### 5.1 Time (**Work & billing > Time**, `ACCOUNTANT_TIME_WRITE`)

Log, change and delete time per client, billable or not, at a rate. Billable time stays **unbilled** until it is put on a fee note.

### 5.2 Fee notes (**Work & billing > Billing**, `ACCOUNTANT_BILLING_WRITE`)

Create a fee note from a fixed fee or from unbilled time. Numbers look like **FN-2026-00001**. VAT is added at the configured rate when it applies. Send it to the client. **A fee note is not a tax invoice** and is labelled FEE NOTE.

If a fee note shows **Not posted to ledger**, its entry in the practice's books could not be made (for example the chart of accounts has no receivables account). The fee note is still valid; ask whoever looks after the books to fix the account and clear the posting problem in the Accounting queue.

### 5.3 Payments (`ACCOUNTANT_PAYMENT_RECORD`)

Record the payment against the fee note; it becomes Partly paid or Paid. Raising a fee note and recording its payment are separate permissions so they can be given to two people.

### 5.4 Recurring services (**Work & billing > Recurring services**)

Set up a service (bookkeeping, VAT returns, payroll, annual financial statements, tax returns, advisory, other) with a frequency (monthly, quarterly, annually) and a fee. A daily job creates the **runs** that come due. **A run bills nothing**; billing it is a separate step needing `ACCOUNTANT_BILLING_WRITE`, and the fee has **no VAT added** automatically.

### 5.5 Workload and WIP (**Work & billing > Workload & WIP**, `ACCOUNTANT_PRACTICE_READ`)

Who has how much on, unbilled work by age (0 to 30, 31 to 60, 61 to 90, over 90 days), and billed versus standard value.

### 5.6 Tax invoices and credit notes

**Off by default.** To switch on (partner permissions `ACCOUNTANT_BILLING_CONFIG` and `ACCOUNTANT_TAX_INVOICE_ISSUE`), go to **Records > Tax rules** and satisfy every item it lists:

1. Confirm the practice is VAT registered, and note who confirmed it and how.
2. The practice profile holds a valid VAT number.
3. A tax practitioner has approved a `VAT_INVOICE` rule set (section 7.5).
4. Switch tax invoices on. The screen lists anything still missing and refuses until nothing is.

Once on, open a fee note's client and use **Tax invoices and credit notes** to issue a tax invoice from a fee note (one per fee note). Numbers are **TI-000001**, credit notes **CN-000001**; they are never edited. **A mistake is corrected with a credit note**, which needs a reason and cannot take back more than remains on the invoice. **A credit note is recorded but not yet posted to the ledger and does not reduce the fee note's balance**; make the matching journal in the ledger until that is built.

---

## 6. The client's books

**Menu: Records > Journals.**

- **Create** a journal (`ACCOUNTANT_JOURNAL_WRITE`). Debits must equal credits. It starts Prepared.
- **Submit for review, approve and post** (`ACCOUNTANT_JOURNAL_POST`). **You cannot post a journal you prepared**; someone else must.
- A posted journal can be reversed.
- The client's **chart of accounts** and **trial balance** are on the same screen (the chart needs `JOURNAL_WRITE`, the trial balance `FINANCE_READ`).
- **Months view**: twelve months with status and the count of unposted journals. **Close** a month (`ACCOUNTANT_PERIOD_CLOSE`) after its last day, once every journal in it is posted or reversed. **Reopen** (`ACCOUNTANT_PERIOD_REOPEN`) needs a reason of 10 to 500 characters and is refused while the financial year is signed off. A closed month takes no new journals.

**Workpapers** (**Records > Workpapers**): upload files into a client's folders (`ACCOUNTANT_WORKPAPER_WRITE`); each file goes Draft, Prepared, Reviewed, Signed off. You cannot review or sign off your own file. Sending a reviewed or signed-off file back asks for a reason, shown in the audit log. A signed-off file cannot be deleted or replaced until reopened. Deleted files can be restored.

---

## 7. FICA, risk and rules

### 7.1 FICA documents (`ACCOUNTANT_FICA_WRITE` to upload, `ACCOUNTANT_FICA_APPROVE` to verify)

Upload identity and verification documents with an expiry date. A person with the approve permission verifies them and marks the client's FICA complete. The practice is reminded 30, 7 and 1 days before a document expires.

### 7.2 FICA risk profile (`ACCOUNTANT_FICA_PROFILE_READ`, `_WRITE`)

The panel records facts: business type, country, purpose of the relationship, source of funds, whether the beneficial owners are confirmed, a screening note, and when the next review is due (default 12 months). For **each person linked** to the client (owner, director, trustee, partner) record a **PEP check**: not a PEP, domestic PEP, foreign PEP, family member or close associate, or not checked yet. A completed check needs **how** it was checked and **when**; a PEP or associate also needs a note on the position or relationship.

The panel shows flags: a **foreign PEP is flagged high**; a domestic PEP or an associate is flagged for an individual assessment; an unchecked person, missing facts, unconfirmed owners or an overdue review are flagged as incomplete. **The overall line is a suggestion for a person, never a rating.** It changes nothing and blocks nothing.

### 7.3 Suggested risk rating and recorded assessments

A client's rating (Low, Medium, High) is set by staff. The system **suggests** one from what the practice already holds, with the reasons. It never changes your rating. The **Needs attention** screen lists clients whose suggestion is higher than the rating set. **A Low suggestion is not a clearance.** Someone with `ACCOUNTANT_FICA_PROFILE_WRITE` can **record** today's suggestion; the record keeps the score, the factors, your rating then and the **rule version** used, and can never be edited or deleted. When the rules change the panel marks older records "the rules have changed since" so a new one can be recorded.

### 7.4 Accountable institution

Under the FIC Act some practices are accountable institutions. The profile screen states whether the practice has **confirmed** it is one; it starts as not confirmed and nothing is switched on or off by it. A person with `ACCOUNTANT_PRACTICE_MANAGE` records the answer.

### 7.5 Rule screens (**Records > Tax rules** and **Records > Risk rules**)

Both screens work the same way and are for partners and the compliance officer.

1. **Propose** a new version with an effective date and a summary of what changed (`..._MANAGE`).
2. **Submit** it for approval.
3. A different person **approves** it (`..._APPROVE`) or **rejects** it with a reason.

**Tax rules** approval needs the reviewing practitioner's name, professional body registration number, the approval date (not in the future) and the SARS or legislative reference. Until a set is approved and in force the screen shows **TAX RULES PENDING APPROVAL**. Approving does not yet make the deadline engine use the set (that is deliberate; see [12-DECISIONS-AND-OPEN-ITEMS.md](12-DECISIONS-AND-OPEN-ITEMS.md)).

**Risk rules** hold points for each factor (0 to 10), where Medium and High start, and the practice's high-risk country list (empty until the compliance officer fills it). **A rule set cannot be approved until a compliance officer is named** on the screen; if the officer is linked to a user, only that user can approve. Until a set is approved the built-in weights are used and the screens say so. Approved versions are never edited; the screen shows how each version differs from the one before.

---

## 8. Practice management

- **Needs attention** (**Work & billing > Needs attention**, `ACCOUNTANT_PRACTICE_READ`): deadlines at risk, clients late with documents, FICA gaps, people with too much on, unbilled work over 60 days, billing well below time spent, recurring fees to bill, and clients whose risk suggestion is above their rating. It lists only clients you may see.
- **Trends** (on the same screen): seven measures over 30 days, 90 days, 6 months or 12 months. Every measure is lower-is-better, so a falling line is Improving. Trends begin on the first day after deployment and **cannot be back-filled**. They are practice totals, so they show only to people who see all clients.
- **Usage** (**Records > Usage**, `ACCOUNTANT_PRACTICE_MANAGE`): active clients, staff, portal users, branches, fee notes, tax documents, requests, documents stored and storage, today and by month. **Counts only; nothing is limited.**

---

## 9. Walk-through checklist after a release

Use a test practice or a copy. A person who holds every accountant permission plus `ACCOUNTANT_ALL_CLIENTS` can do all of it; repeat sections marked (restricted) as a person without `ALL_CLIENTS`.

**Setup and access**
- [ ] The Accountant module opens on the dashboard; the menu shows 15 sections for a full-permission user.
- [ ] (restricted) A user without `ALL_CLIENTS` sees only assigned clients and gets a refusal opening another client's URL.
- [ ] (restricted) A user without `FINANCE_READ` sees "Not shown" instead of money on the dashboard and client page.

**Clients**
- [ ] Add a client; assign a staff member; archive refused while a fee note is outstanding.
- [ ] Create a group, put two clients in it, open **Group statement** and **Print**.
- [ ] Create a branch, move a client, filter the list by branch; deleting a non-empty branch is refused.
- [ ] Lifecycle: start onboarding, see what is missing, move with a reason, try to close a client that is not ready (refused), override as a partner (recorded).
- [ ] Ownership: add a shareholder at 60% and another at 50% (second refused); add a link that would create a cycle (refused).

**Billing and books**
- [ ] Log time, create a fee note from it, record a payment; fee note statuses change.
- [ ] Remove a needed account from a test client's chart, create a fee note: it is issued and shows **Not posted to ledger**.
- [ ] Create a journal as one user; posting it as the same user is refused; posting as another works.
- [ ] Close a month (refused before its last day, or with an unposted journal); reopen needs a reason.
- [ ] Sign off a financial year as the preparer (refused when others hold the permission).

**Workpapers**
- [ ] Upload a file, prepare it, review it as another user; the preparer cannot review; a signed-off file cannot be deleted.

**FICA and risk**
- [ ] Open the FICA risk profile; record a foreign PEP on a linked person (flagged high); an unchecked person is flagged incomplete.
- [ ] Record an assessment; edit and delete are not offered. Propose a risk rule version, submit it, try to approve with no compliance officer named (refused).
- [ ] Without `FICA_PROFILE_READ` the profile panel is absent and the risk factors show no PEP wording.

**Tax**
- [ ] **Records > Tax rules** shows **TAX RULES PENDING APPROVAL** and lists what stops tax invoices being switched on.
- [ ] Switching on with items missing is refused with the list.

**Practice**
- [ ] Needs attention loads; Trends say "not enough history yet" on day one and fill over the following days (the job runs at 05:55).
- [ ] Usage shows today's counts (the daily job runs at 05:58; "today" is measured live).
- [ ] A recurring service creates a run when due; billing the run needs `BILLING_WRITE` and adds no VAT.

**Portal** (section 11)
- [ ] Invite a portal user; they register, accept, see their client's fee notes; they cannot see another client's data.

---

## 10. Messages you may see

| Message or code | Meaning and what to do |
|---|---|
| `CLIENT_NOT_ASSIGNED` | You are not assigned to this client and lack `ACCOUNTANT_ALL_CLIENTS`. Ask a manager to assign you |
| `SEGREGATION_OF_DUTIES` | You prepared this item, so someone else must review or sign it off |
| `SAME_PERSON` | You prepared this journal; another person must approve and post it |
| `SIGNOFF_PERMISSION_REQUIRED` / `REVIEW_PERMISSION_REQUIRED` | You lack the permission for this step |
| `FILE_LOCKED` | The file is signed off. Reopen it (with a reason) before changing it |
| `PERIOD_LOCKED` | The month is closed. Reopen it, or date the journal in an open month |
| `ENGAGEMENT_SIGNED_OFF` | The financial year is signed off. A partner must reopen it |
| `JOURNAL_UNBALANCED` | Debits and credits differ; the message gives both totals |
| `CLOSE_REFUSED` / `REOPEN_REFUSED` | The message says why (month not over, journals unposted, missing reason, year signed off) |
| `LIFECYCLE_MOVE` | The move is not allowed, a reason is missing, or the client is not ready and you cannot override |
| `GATE_CLOSED` | Tax invoices are not switched on; the message lists what is missing |
| `TAX RULES PENDING APPROVAL` / `RISK_RULES_PENDING_APPROVAL` | No approved rule set is in force. Features that need one stay off, or built-in defaults apply |
| `BAD_APPROVAL` | Approval is missing a required detail, or you proposed this version yourself |
| `BAD_OFFICER` | The compliance officer details are incomplete |
| `CLIENT_HAS_OUTSTANDING_INVOICES` | Settle or write off the client's fee notes before archiving |
| `NO_PORTAL_ACCESS`, `EMAIL_MISMATCH`, `ACCOUNT_EXISTS`, `INVALID_INVITE`, `INVITE_EXPIRED` | (portal) No grant for that client; an invitation sent to a different email; an account already exists for the invited email; the invite link is wrong, expired or used. Invite again if needed |

---

## 11. The client portal

Clients use their own portal login, separate from staff login.

**Staff**: invite a portal user from the client's workspace (`ACCOUNTANT_PORTAL_MANAGE`); the invitation is emailed with a link. The list shows each invitation as pending, active or revoked, and a grant can be revoked. A client who already has a portal account accepts the new invitation while logged in. What the client sees and does is in [15-CLIENT-PORTAL-GUIDE.md](15-CLIENT-PORTAL-GUIDE.md), which you can give to them.

**The client** can: see the clients they have access to; see fee note history and download a fee note PDF; upload (up to 10 MB) and download FICA documents; see document requests and mark them as submitted, which asks staff to review (it does not complete them); see tax deadlines.

**The client cannot see**: tax invoices, the FICA risk profile, PEP checks, risk ratings or any other client's data. Registration and login are rate limited (registration 5 per hour, login 10 per 10 minutes), so a client who mistypes repeatedly will be asked to wait.
