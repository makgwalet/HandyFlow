# Desk module: test data pack (key-in script)

All data is fictional. Use a **test company only**. Email addresses use `example.com`, which never delivers to a real person (if you want to see emails arrive, swap in your own inbox using `+tags`, e.g. `you+thandi@yourdomain.co.za`).

Attachments are in `desk-test-attachments.zip` (folders `VALID`, `INVALID`, `BULK-21-files`). File numbers below (A01...) refer to those files.

Rules the data is built around (from `docs/desk/BUSINESS-RULES.md`): staff files up to 10 MB, customer files up to 5 MB; 20 files per ticket, 10 from a customer; PDF, PNG, JPEG, Word, Excel only; priority from impact + urgency (2-3 LOW, 4 NORMAL, 5 HIGH, 6 URGENT); public portal limit 20 requests per hour per address.

---

## 0. Attachment files

| ID | File | Use it to prove |
|---|---|---|
| A01 | VALID/01-invoice-INV-20418.pdf | normal PDF accepted |
| A02 | VALID/02-quote-Q-7731.pdf | second PDF |
| A03 | VALID/03-screenshot-error-description.pdf | PDF on an IT ticket |
| A04 | VALID/04-photo-damaged-pallet.png | PNG accepted |
| A05 | VALID/05-screenshot-error.png | PNG |
| A06 | VALID/06-site-photo.jpg | JPEG accepted |
| A07 | VALID/07-complaint-letter.docx | Word accepted |
| A08 | VALID/08-stock-list.xlsx | Excel accepted |
| A09 | VALID/09-pdf-4.9MB... | just under customer limit: **accepted** |
| A10 | VALID/10-pdf-9.8MB... | staff **accepted**; customer **refused** (over 5 MB) |
| X11 | INVALID/11-pdf-5.5MB... | customer **refused**, staff accepted |
| X12 | INVALID/12-pdf-10.5MB... | staff **refused** |
| X13 | INVALID/13-program-renamed-invoice.pdf | a program disguised as PDF: **refused** |
| X14 | INVALID/14-notes.txt | text: **refused** |
| X15 | INVALID/15-customers.csv | CSV: **refused** |
| X16 | INVALID/16-script.sh | script: **refused** |
| X17 | INVALID/17-setup.exe | program: **refused** |
| X18 | INVALID/18-fake-photo.png | text pretending to be PNG: **refused** (contents must match name) |
| X19 | INVALID/19-page.html | HTML: **refused** |
| X20 | INVALID/.hidden-name.pdf | real PDF, name starts with a dot: **accepted, name cleaned** (leading dot removed) |
| X21 | INVALID/21-eicar... | placeholder note only. For a real scanner test, download the standard EICAR test string yourself from eicar.org and save as `eicar.pdf`; expected **refused** if a scanner is running, otherwise kept as "Not scanned" |
| B01-B21 | BULK-21-files/bulk-01..21.pdf | 21 small PDFs: the **21st is refused** on one ticket (staff limit 20); the **11th is refused** from a customer (limit 10) |

---

## 1. Test people (create users, then give each the permissions shown)

| Name | Email | Permissions | Role in the tests |
|---|---|---|---|
| Naledi Mokoena | naledi.test@example.com | DESK_ADMIN, DESK_MANAGE, DESK_VIEW_ALL, DESK_READ | Administrator |
| Sipho Dlamini | sipho.test@example.com | DESK_MANAGE, DESK_VIEW_ALL, DESK_READ | Agent 1 |
| Aisha Patel | aisha.test@example.com | DESK_MANAGE, DESK_VIEW_ALL, DESK_READ | Agent 2 (approver) |
| Johan Pretorius | johan.test@example.com | DESK_READ only | Reader (sees only own/assigned/team tickets) |
| Lerato Khumalo | lerato.test@example.com | DESK_MANAGE, DESK_READ, DESK_CONFIDENTIAL | HR confidential holder |

Customers (no logins; used on the portal and as requesters):

| Name | Email | Phone |
|---|---|---|
| Thandi Nkosi | thandi.nkosi@example.com | 082 555 0101 |
| Pieter van der Merwe | pieter.vdm@example.com | 083 555 0102 |
| Fatima Essop | fatima.essop@example.com | 084 555 0103 |
| (no email) Walk-in customer | leave blank | 011 555 0104 |

---

## 2. Setup data (Settings, Teams, Categories)

### 2.1 Settings

| Field | Value |
|---|---|
| Profile | BUSINESS_HELPDESK (later switch to IT_ESM for test S3) |
| Ticket prefix | `HD` (later change to `SUP` for test S2) |
| Contact address | desk.test@example.com |
| Reply window (days) | 7 |

### 2.2 Teams

| Team | Members |
|---|---|
| Service Desk | Sipho Dlamini, Aisha Patel, Johan Pretorius |
| Finance Support | Aisha Patel |

### 2.3 Categories

| Name | Description | Colour | Sort |
|---|---|---|---|
| Billing | Invoices and payments | #E67E22 | 1 |
| Delivery | Late or damaged goods | #2980B9 | 2 |
| IT Support | Logins and equipment | #8E44AD | 3 |
| HR | People matters | #C0392B | 4 |
| General | Anything else | #7F8C8D | 5 |

### 2.4 Priority matrix (leave built-in, then override one cell)

Built-in: HIGH+HIGH = URGENT, MEDIUM+MEDIUM = NORMAL (score 4), LOW+LOW = LOW. **Override one cell:** impact LOW + urgency HIGH (built-in score 4 = NORMAL) set to **HIGH**. Expected after the override: a ticket with LOW/HIGH shows HIGH (see T08).

### 2.5 SLA policy (hours)

| Priority | First response | Resolution |
|---|---|---|
| URGENT | 1 | 4 |
| HIGH | 2 | 8 |
| NORMAL | 4 | 24 |
| LOW | 8 | 72 |

(If there is no screen for SLA hours, these come from the database; see KNOWN-LIMITS S3. Use the defaults and note the result.)

### 2.6 Business calendar

Work days Mon-Fri, 08:00-17:00, time zone Africa/Johannesburg, holidays: 2026-12-16 (Day of Reconciliation), 2026-12-25, 2026-12-26. Start with "working hours only" **off**.

### 2.7 Escalation (SLA warning) rules

| Clock | Percent | Notify |
|---|---|---|
| FIRST_RESPONSE | 50 | ASSIGNEE |
| RESOLUTION | 80 | ADMIN |

---

## 3. Staff-created tickets (key in as Naledi unless stated)

Impact/urgency columns drive priority. "Expect" is what to verify.

| # | Channel | Type | Requester | Subject | Description | Category | Impact / Urgency | Assign | Expect |
|---|---|---|---|---|---|---|---|---|---|
| T01 | HELPDESK | Incident | Thandi Nkosi, thandi.nkosi@example.com, 082 555 0101 | Invoice INV-20418 shows wrong VAT | The VAT on invoice INV-20418 is calculated on the delivery fee twice. Total should be R 8,100.00 excl VAT. Please correct and reissue. | Billing | HIGH / HIGH | Sipho | priority URGENT, number `HD-2026-000001` (or next), attach A01 |
| T02 | HELPDESK | Service request | Pieter van der Merwe, pieter.vdm@example.com | New cordless drill kit order | Please quote 10 cordless drill kits for our Pretoria branch, delivery before 15 December. | General | MEDIUM / MEDIUM | none | priority NORMAL, attach A02 |
| T03 | HELPDESK | Complaint | Fatima Essop, fatima.essop@example.com, 084 555 0103 | Pallet arrived damaged | Order 5521 arrived two weeks late and the pallet was crushed. Photos attached. We want a refund of the delivery fee. | Delivery | HIGH / MEDIUM | Aisha | priority HIGH, attach A04, A06, A07 |
| T04 | INTERNAL | Incident | Johan Pretorius (use his name) | Cannot log in to payroll system | Since 08:30 the payroll login says "Session expired" straight after the password. Affects the whole finance office. | IT Support | HIGH / HIGH | Sipho | channel INTERNAL, URGENT, attach A03, A05 |
| T05 | INTERNAL | Maintenance | Naledi Mokoena | Aircon in server room not cooling | Server room temperature reads 31 C. Technician quote attached. | General | MEDIUM / HIGH | none | NORMAL or HIGH per grid (score 5 = HIGH), attach A02 |
| T06 | HELPDESK | Enquiry | Walk-in customer, phone only, **no email** | Opening hours over Christmas | Customer phoned to ask if the depot is open on 24 and 31 December. | General | LOW / LOW | none | LOW; resolving sends **no** email (no address) |
| T07 | HELPDESK | Vendor query | Pieter van der Merwe | Supplier statement mismatch | Our statement from Bolt Supplies lists a payment of R 12,400.00 on 12 Nov that we cannot find. | Billing | MEDIUM / HIGH | none | score 5 = HIGH; attach A08 |
| T08 | HELPDESK | Incident | Thandi Nkosi | Printer offline | Front-desk printer shows offline since this morning. | IT Support | LOW / HIGH | none | with the 2.4 override expect **HIGH** |
| T09 | HELPDESK | Enquiry | Fatima Essop | Do you stock M8 bolts? | Need 500 x M8 bolts and nuts, stainless. | General | LOW / LOW | none | priority set by hand: choose **NORMAL** and leave reason blank: **refused**; add reason "VIP customer" : accepted and shows "(set by hand)" |

### 3.1 Field-limit and validation cases (all should be refused with a clear message)

| # | Try | Expected |
|---|---|---|
| V01 | Subject empty | refused |
| V02 | Subject of 201 characters | refused (limit 200) |
| V03 | Description of 10,001 characters | refused (limit 10,000) |
| V04 | Requester email `thandi@` | refused (bad email) |
| V05 | Requester name empty | refused |
| V06 | Type = Access while profile is BUSINESS_HELPDESK | refused `DESK_TYPE_NOT_ALLOWED` |
| V07 | Priority override reason of 501 characters | refused |

Useful long strings: generate 201 characters with `python3 -c "print('A'*201)"` and 10,001 with `python3 -c "print('B'*10001)"`.

### 3.2 Lifecycle script (use T01)

| Step | Action | Expect |
|---|---|---|
| L1 | Start | status IN_PROGRESS |
| L2 | Wait for customer | WAITING_ON_CUSTOMER, SLA clock paused |
| L3 | Start | deadline moved out by the wait |
| L4 | Public reply: "We have corrected the VAT and reissued INV-20418." | first-response met |
| L5 | Resolve | RESOLVED, email to thandi.nkosi (with 1-5 rating links) |
| L6 | Close | CLOSED, read-only |
| L7 | Try Close again | refused 409 |
| L8 | Reopen | OPEN again |
| L9 | Try Start on a RESOLVED ticket (use T04 after resolving) | refused 409 |
| L10 | Internal note: "Checked with finance, credit note CN-9021 raised." | visible to staff only |

---

## 4. Customer portal (signed out, private window)

### 4.1 Public request form

| # | Name | Email | Phone | Subject | Description | Expect |
|---|---|---|---|---|---|---|
| P01 | Thandi Nkosi | thandi.nkosi@example.com | 082 555 0101 | Wrong delivery address on order 5530 | Order 5530 went to our old Durban address. New address: 14 Loop Street, Cape Town 8001. | reference and tracking link shown; priority NORMAL, channel HELPDESK, unassigned, confidential cannot be set |
| P02 | Pieter van der Merwe | pieter.vdm@example.com | | App crashes on stock count | The handheld app closes when I scan more than 50 items in one session. | ticket appears for staff, shared contact address emailed |
| P03 | Test <script>alert(1)</script> | thandi.nkosi@example.com | | <b>Bold</b> subject test | Line one\nLine two with a link http://example.com/phish | text shown as plain text, nothing rendered or run |
| P04 | (name blank) | | | | | refused |
| P05 | Fatima Essop | not-an-email | | Test | Test | refused |

Rate limit (R1): submit P01's content **21 times within one hour from one address**. The 21st must be refused with a clear message. (Use a throwaway name like "Rate Test 01..21".)

### 4.2 Portal replies and reopen rules (use a ticket you resolved)

| # | Setup | Customer reply text | Expect |
|---|---|---|---|
| RP1 | Ticket resolved 2 days ago | "Thanks, but the invoice still shows the old VAT." | reopens |
| RP2 | Ticket resolved, window 7 days, resolved **30 days ago** (ask a developer to back-date, or wait) | "Same problem again." | follow-up ticket created, linked both ways |
| RP3 | Ticket closed | "Is anyone there?" | follow-up ticket created |
| RP4 | Ticket open | "Here is the photo you asked for." + A04 | reply and file appear for staff |
| RP5 | Ticket open | reply with A09 (4.9 MB) | accepted |
| RP6 | Ticket open | reply with A10 (9.8 MB) or X11 (5.5 MB) | refused, over 5 MB |
| RP7 | Ticket open | reply with X13, X14, X17, X18 | each refused |
| RP8 | Ticket open | add 10 files (B01-B10), then B11 | the 11th refused |
| RP9 | Ticket open | a staff internal note exists | customer never sees it |

### 4.3 CSAT

| # | Action | Expect |
|---|---|---|
| C1 | Click rating link "5" in the resolved email | page opens with 5 ready, nothing saved yet |
| C2 | Confirm 5 with comment "Quick and friendly" | saved, staff see 5 |
| C3 | Change to 2 with comment "Reopened twice" | replaces earlier rating |
| C4 | Rate an open ticket | refused |
| C5 | Comment of 1,001 characters | refused |

---

## 5. Attachments from the staff side (use T03, then T05)

| # | Action | Expect |
|---|---|---|
| F1 | Upload A01-A08 one by one | all accepted, each shows type, size, uploaded by, scan status |
| F2 | Mark A04 "shared with customer" | customer sees it on the portal |
| F3 | Un-share A04 | customer no longer sees it |
| F4 | Upload A10 (9.8 MB) | accepted (staff limit 10 MB) |
| F5 | Upload X12 (10.5 MB) | refused |
| F6 | Upload X13 to X19 | each refused |
| F7 | Upload X20 | accepted, shown as `hidden-name.pdf` |
| F8 | On a fresh ticket upload B01-B20 then B21 | 21st refused |
| F9 | Download A01 | file **saves**, does not open in the browser |
| F10 | Delete A02 | gone permanently, audited |
| F11 | Closed ticket (T01 after L6): upload A01 | refused (closed ticket is read-only) |
| F12 | Reader (Johan) opens a ticket he cannot see and requests a file URL | not found |

---

## 6. Visibility and confidential (log in as each person)

| # | Setup | Expect |
|---|---|---|
| E1 | Johan opens the Desk list | sees only T04 (he is requester/creator if created by him), tickets assigned to him, tickets for the Service Desk team |
| E2 | Assign T02 to team **Service Desk** | Johan can now see it |
| E3 | Create **confidential**: Subject "Disciplinary hearing: warehouse supervisor", Description "Notes for the hearing on 10 December. Do not discuss.", Category HR, restriction category HR, access list: Lerato Khumalo, creator: Naledi | Naledi (creator) sees it |
| E4 | Sipho (VIEW_ALL, not creator) opens it | **404 / not found** |
| E5 | Lerato (on access list and DESK_CONFIDENTIAL) opens it | visible, opening logged |
| E6 | Summary counts and reports for Sipho | exclude the confidential ticket |
| E7 | Link the confidential ticket to a problem | refused |
| E8 | Public portal tries to create confidential | cannot |
| E9 | Assign confidential ticket to nobody, check shared inbox | **no** email to desk.test@example.com |
| E10 | Lift confidentiality as creator | audit entry and internal note |

---

## 7. Service catalogue and approvals

### 7.1 Catalogue items (Settings → Catalogue)

**Item 1: New laptop request**

| Field | Value |
|---|---|
| Name | New laptop request |
| Description | Request a laptop for a new starter or replacement |
| Category | IT Support |
| Type | Service request |
| Impact / Urgency | MEDIUM / MEDIUM |
| Requires approval | yes, approver **Aisha Patel** |
| Show on customer page | yes |
| Form (4 questions) | 1. "Employee name" short text, required. 2. "Start date" date, required. 3. "Laptop type" choice list: Standard, Developer, Design, required. 4. "Needs second monitor" yes/no, optional |

**Item 2: Company letter**

| Field | Value |
|---|---|
| Name | Employment letter |
| Description | Letter confirming employment for banks or visas |
| Category | HR |
| Type | Service request |
| Impact / Urgency | LOW / LOW |
| Requires approval | no |
| Show on customer page | no (staff only) |
| Form | "Purpose" long text, required; "Number of copies" number, optional |

### 7.2 Requests to raise from the portal

| # | Item | Name / email | Answers | Expect |
|---|---|---|---|---|
| CT1 | New laptop request | Thandi Nkosi, thandi.nkosi@example.com | Employee name: Zinhle Mabaso; Start date: 2027-01-11; Laptop type: Developer; Second monitor: Yes | ticket "waiting for approval", Start/Resolve hidden, answers listed as "Question: answer" lines |
| CT2 | New laptop request | answer Laptop type `Gaming` | not in list | refused before a ticket exists |
| CT3 | New laptop request | Start date `31 February` | | refused |
| CT4 | New laptop request | leave "Employee name" empty | | refused |
| CT5 | New laptop request | Employee name of 5,000+ characters | description would exceed 10,000 | refused |
| CT6 | Second laptop request | Aisha raises it herself and also is approver | | Aisha **cannot** approve own request |

### 7.3 Approval decisions (as Aisha, then Naledi)

| # | Action | Expect |
|---|---|---|
| AP1 | Aisha approves CT1 | status moves on, requester emailed, audit `DESK_APPROVAL_APPROVED` |
| AP2 | Second request, decline with no reason | refused |
| AP3 | Decline with reason "Budget frozen until January" | ticket closes, requester emailed |
| AP4 | Sipho (not the approver, not admin) tries to approve | refused |
| AP5 | Naledi (admin) approves a pending one | allowed |

---

## 8. Knowledge base

| # | Title | Summary | Body | Audience | Status steps |
|---|---|---|---|---|---|
| K1 | How to reset your portal password | Steps to get back into the customer portal | 1. Open the login page. 2. Choose "Forgot password". 3. Enter your email address. 4. Open the link we send you within 30 minutes. 5. Choose a new password of at least 10 characters. | Customers | Draft, then Publish |
| K2 | Delivery times by region | Typical delivery days across South Africa | Gauteng: 1-2 working days. Western Cape: 3-4 working days. KwaZulu-Natal: 2-3 working days. Remote areas: up to 7 working days. | Customers | Draft, then Publish |
| K3 | Staff: refund approval limits | Internal rules for refunds | Agents may refund up to R 1,000. Above that a team lead must approve. Above R 10,000 the finance manager decides. | Staff only | Publish |
| K4 | Printer offline checklist | What to try before logging a ticket | Check cable, check power, restart spooler, remove and re-add the printer. | Customers | Draft only |

| # | Test | Expect |
|---|---|---|
| KB1 | Portal while K1, K2 published, K3 staff-only, K4 draft | customer sees K1, K2 only |
| KB2 | Search "password" | K1 first |
| KB3 | On the portal request form type subject "printer is offline again today" | up to 3 suggestions appear (once the subject has two words of four or more letters) |
| KB4 | Archive K2 | disappears from portal |
| KB5 | Archive K4 (still draft) | refused until published |
| KB6 | Click "Yes this helped" / "No" | counts, anonymous |
| KB7 | Title of 201 chars; summary 501; body 20,001 | each refused |

---

## 9. Teams and automation

### 9.1 Automation rules (Business or Enterprise plan)

| Rule | When | If | Do |
|---|---|---|---|
| R-INV | Ticket created | text in subject or description contains `invoice` | set category **Billing**, put in team **Finance Support**, add internal note "Auto: routed to finance" |
| R-URG | Ticket created | priority URGENT | assign **Sipho Dlamini** |
| R-REPLY | Customer replied | any | add internal note "Customer replied, check queue" |
| R-RES | Status changed | new status RESOLVED | add internal note "Resolved: confirm CSAT sent" |

Tests: key in a staff ticket with subject "Credit note for invoice 55102": expect Billing, Finance Support, note. Raise a portal request containing "Invoice" in the description: same. A confidential ticket containing "invoice": rule must **not** run. Check the run log shows Done / Failed. Switch rule off: no longer fires.

Limits to try: 51st rule refused; rule name of 101 chars refused; 6th action refused; note of 2,001 chars refused.

---

## 10. SLA and breach checks

| # | Setup | Expect |
|---|---|---|
| S1 | Create T01-style ticket, details panel | first-response and resolution deadlines match 2.5 hours |
| S2 | Turn "working hours only" on, create a ticket **after 17:00** or on a Saturday | deadline starts next opening (Monday 08:00) |
| S3 | Ticket created before the switch | keeps around-the-clock deadlines |
| S4 | Change priority HIGH to LOW on an unanswered ticket | both deadlines recomputed |
| S5 | Wait for the hourly sweep on a ticket whose deadline has passed (or have a developer back-date `due_at`) | flagged, appears in "SLA breaches" |
| S6 | Warning rule 50% first response with an assignee | one email per ticket, entry in SLA history; run sweep again, **no duplicate** |
| S7 | Unassigned ticket, rule notifies ASSIGNEE | email goes to contact address; **not** for a confidential ticket |

---

## 11. Problems, changes, major incidents

### 11.1 Problem

| Field | Value |
|---|---|
| Title | Recurring VAT error on invoices with delivery fees |
| Description | Three tickets in November share the same VAT miscalculation. |
| Priority | HIGH |
| Owner | Sipho Dlamini |
| Link tickets | HD-2026-000001 (T01 number as created) |

Flow: New → Investigating → Known error **without** workaround (refused) → add workaround "Finance reviews invoices with delivery fee before sending" → Known error ok → Resolved needs root cause "Delivery fee included in VAT base twice" and resolution "Fixed invoice template v4" → Closed.

### 11.2 Change

| Field | Value |
|---|---|
| Kind | Change, type **Normal**, risk Medium |
| Title | Deploy invoice template v4 |
| Description | Replace the invoice template to stop double VAT on delivery fees. |
| Planned start | tomorrow 20:00 |
| Planned end | tomorrow 21:30 |
| Implementation plan | 1. Back up template v3. 2. Upload v4. 3. Print test invoice INV-TEST-1. |
| Back-out plan | Re-upload template v3 from backup. |
| Test plan | (needed only for high risk) |
| Approver | Aisha Patel |

Checks: send without plans: refused; end before start: refused; requester Naledi cannot be approver; Aisha approves; reject needs reason; a second change with overlapping window shows a **warning** (not a block); high-risk change without test plan: refused; standard change with risk High: refused.

### 11.3 Major incident

| Field | Value |
|---|---|
| Title | Warehouse management system down |
| Description | Nobody can scan pallets. Dispatch stopped. |
| Severity | SEV1 |
| Owner | Naledi Mokoena |
| Tickets | T04 |

Flow: Declared → Investigating → Identified → Resolved needs resolution "Database restarted, index rebuilt" → Closed needs review "Add monitoring on disk space". False alarm: declare and close without resolving: needs a reason "Test alert".

Concurrency: open the same problem in two browsers, save in both: the second says "Someone else changed this record".

---

## 12. Reports and plans

| # | Test | Expect |
|---|---|---|
| RE1 | Report last 30 days | counts match tickets keyed in (see section 3, roughly 15+) |
| RE2 | Custom range 367 days | refused |
| RE3 | End date in the future | refused |
| RE4 | CSV on non-Enterprise tier | refused |
| RE5 | CSV on Enterprise: put a ticket with subject `=1+1` and another `-cmd` and `@sum` | each cell starts with an apostrophe |
| RE6 | Reader (Johan) report totals | smaller than Naledi's |
| PL1 | Set tier STARTER (test company) and push meters above 80% | warning strip shown |
| PL2 | Hard cap on (test company only): staff ticket over cap | refused `DESK_TICKET_CAP_REACHED`; a portal ticket still accepted |

---

## 13. Numbers to keep tidy

- Ticket numbers use `HD-2026-NNNNNN`. After changing prefix to `SUP`, **new** tickets read `SUP-2026-...`; old ones keep `HD`.
- Change profile to IT_ESM: type list shows Incident, Service request, Enquiry, Access only; old tickets keep their type.

## 14. Sign-off sheet

| Area | Pass | Fail | Notes |
|---|---|---|---|
| Staff tickets (3) | | | |
| Validation (3.1) | | | |
| Lifecycle (3.2) | | | |
| Portal (4) | | | |
| Attachments (0, 5) | | | |
| Visibility / confidential (6) | | | |
| Catalogue and approvals (7) | | | |
| Knowledge base (8) | | | |
| Automation (9) | | | |
| SLA (10) | | | |
| Problems, changes, incidents (11) | | | |
| Reports and plans (12) | | | |
