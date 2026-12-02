# Creative: test data to key in

Companion to the [test plan](CREATIVE-TEST-PLAN.md). Written 2 December 2026 (a Wednesday). **Attachments** are in the separate zip `creative-test-attachments.zip` (17 valid files with SHA-256 checksums, 12 files that must be refused). Nothing here has been run against the system; "Expect" lines are what the code and rules say should happen.

**Run order:** A, B, C, D steps 1 to 16, G, H, then D17 (deliver), then E, F, I, J, K, L, W. H and G need J1 still live, so deliver last. Key the data exactly as shown. Every record you create has the prefix **TST-** in its title or name so it can be found and deleted afterwards. All money excludes VAT. Dates assume you run this on **Wed 2 Dec 2026**; if you run on another day, shift the dates in sections W (workload) and the "this week" lines, and keep everything else.

## 0. Setup data

### 0.1 Companies and users

| Key | Company | Name | Email (use a mail catcher) | Role | Used in |
|---|---|---|---|---|---|
| ADM | A | Test Admin | admin.a@tst-studio-a.example | ADMIN | all |
| PRD | A | Thandi Mokoena | thandi.mokoena@tst-studio-a.example | PRODUCER | D, B, E, G, K |
| CLS | A | Sipho Ndlovu | sipho.ndlovu@tst-studio-a.example | CLIENT-SERVICE | A, D, K |
| FIN | A | Naledi Pillay | naledi.pillay@tst-studio-a.example | FINANCE | C, E, I, J |
| RO | A | Pieter van Wyk | pieter.vanwyk@tst-studio-a.example | a role with only CREATIVE_READ (create it: name TST-READONLY) | K |
| ADM-B | B | Other Admin | admin.b@tst-studio-b.example | ADMIN | L |

Company A has modules **creative** and **invoicing** on, VAT registered (15 %) so draft invoices show VAT. Company B has creative on.

### 0.2 Customers (CRM, company A)

| Key | Name | Contact | Email | Phone |
|---|---|---|---|---|
| ACME | TST-Acme Foods (Pty) Ltd | Lerato Dlamini | lerato.dlamini@acme-foods.example | 011 555 0101 |
| BETA | TST-Beta Outdoor Gear | Ruan Botha | ruan.botha@beta-outdoor.example | 021 555 0102 |
| ZOE | TST-Zoë's Café – Brand & Co | Zoë Marais | zoe.marais@zoes-cafe.example | 031 555 0103 |

Company B: one customer **TST-Other Co**.

### 0.3 Approvers (emails to a mail catcher)

| Name | Email |
|---|---|
| Lerato Dlamini | lerato.dlamini@acme-foods.example |
| Mandla Nkosi | mandla.nkosi@acme-foods.example |
| Aisha Patel | aisha.patel@acme-foods.example |

### 0.4 Jobs used across the scripts

| Key | Title | Customer | Type | Priority | Due | Budget | Quoted amount | Assignee | Script |
|---|---|---|---|---|---|---|---|---|---|
| J1 | TST-J1 Acme Spring Campaign | ACME | SOCIAL_MEDIA | HIGH | 2027-01-29 | (blank) | via quote (section C) | PRD | A, B, C, D, G, H |
| J2 | TST-J2 Costing Poster Run | ACME | PRINT | NORMAL | 2027-01-15 | 10000 | 25000 (typed) | PRD | E |
| J3 | TST-J3 Packaging Revisions | BETA | PACKAGING | NORMAL | 2027-02-26 | (blank) | via quote | PRD | F |
| J5 | TST-J5 Proof Types | ACME | LOGO | NORMAL | (blank) | (blank) | (blank) | PRD | D (spare job for file types, video, parallel, reject, cancel) |
| J4 | TST-J4 Acme Monthly Social | ACME | SOCIAL_MEDIA | LOW | (blank) | (blank) | (blank) | PRD | I |
| J4b | TST-J4b Beta Monthly Content | BETA | COPYWRITING | LOW | (blank) | (blank) | (blank) | PRD | I |
| R1 to R4 | see section J | ACME / BETA | | | | | | | J |
| JW | TST-JW Workload Job | ZOE | BRANDING | NORMAL | 2027-03-31 | (blank) | (blank) | PRD | W |
| JT | TST-JT Template Target | ACME | LOGO | NORMAL | (blank) | (blank) | (blank) | PRD | B |
| JX | `=SUM(1+1)` TST-JX Formula Title | ZOE | OTHER | LOW | (blank) | (blank) | 1000 | PRD | J (CSV) |
| JB | TST-JB Other Company Job | TST-Other Co | LOGO | NORMAL | (blank) | (blank) | (blank) | ADM-B | L |

Job descriptions (use for any job): `Test description. Includes <b>markup</b> & "quotes" and a unicode name: Zoë.` Expect everything shown as plain text, never rendered as markup.

## A. Enquiry to job (as CLS)

| # | Field | Value |
|---|---|---|
| E1 | Customer | ACME |
| | Contact name / email / phone | Lerato Dlamini / lerato.dlamini@acme-foods.example / 011 555 0101 |
| | Subject | TST-E1 Spring campaign: logo refresh and social pack |
| | Job type | SOCIAL_MEDIA |
| | Source | Website form |
| | Message | We need a refreshed logo and 10 social posts for the spring promotion launching 1 February 2027. Budget around R40,000. |
| E2 | Customer | BETA, contact Ruan Botha, ruan.botha@beta-outdoor.example |
| | Subject | TST-E2 Catalogue photoshoot 2027 |
| | Job type | PHOTOGRAPHY |
| | Message | Quote for a 2-day product shoot, 60 items. |
| E3 | Customer | (none) contact **Walk-in Prospect**, no email, subject **TST-E3 Business cards**, type OTHER |

Steps and expectations:
1. Create E1, E2, E3. **Expect** three NEW enquiries. An invalid email (`not-an-email`) on a fourth is refused.
2. Convert E1. **Expect** a job in BRIEFING linked to ACME, message carried over. **Rename that job to J1's title** (`TST-J1 Acme Spring Campaign`) and set the J1 values from section 0.4. The enquiry shows CONVERTED with the job.
3. Try to mark E1 lost. **Expect** refusal. Try to edit E1. **Expect** refusal (not NEW).
4. Mark E2 lost with reason `Client chose another studio on price.` **Expect** LOST. Reopen. **Expect** NEW. Mark lost again with an **empty** reason. **Expect** refused.
5. Create E4: type value `NOT_A_TYPE`. **Expect** `CREATIVE_BAD_JOB_TYPE`.
6. As RO try to create an enquiry. **Expect** 403.

## B. Brief, plan, template (as PRD/CLS)

### B1 Brief on J1

Partial save:

| Field | Value |
|---|---|
| Objectives | Refresh the Acme logo and launch a 10-post spring social campaign. |

**Expect** "missing: target audience, deliverables"; the job can still START.

Complete save:

| Field | Value |
|---|---|
| Objectives | Refresh the Acme logo and launch a 10-post spring social campaign. |
| Target audience | Urban families aged 25 to 45 who shop weekly for fresh produce. |
| Key message | Fresh, local, every day. |
| Tone | Warm, plain, optimistic. No jargon. |
| Deliverables | 3 logo concepts; final logo pack; 10 social posts (1080x1080); brand guideline PDF. |
| Reference notes | Look at the attached brand_guidelines.pdf for colours. |
| Constraints | Must work on a white and a dark background; no stock photos of people. |
| Approver name / email | Lerato Dlamini / lerato.dlamini@acme-foods.example |

**Expect** complete. Save again with the Tone field emptied. **Expect** Tone cleared.

### B2 Plan on J1

| Type | Title | Due | Estimated hours | Assignee |
|---|---|---|---|---|
| Milestone | Concepts | 2026-12-12 | | |
| Milestone | Production | 2026-12-17 | | |
| Milestone | Delivery | 2026-12-21 | | |
| Task (Concepts) | Moodboard | 2026-12-09 | 4 | PRD |
| Task (Concepts) | Concept options A and B | 2026-12-12 | 8 | PRD |
| Task (Production) | Design 10 posts | 2026-12-17 | 16 | PRD |
| Task (Production) | Write captions | 2026-12-15 | 6 | CLS |
| Task (Delivery) | Export final files | 2026-12-21 | 2 | PRD |

Steps: set Moodboard DONE, leave Concept options open, then complete milestone Concepts. **Expect** refused until Concept options is DONE. Add a task to a completed milestone. **Expect** refused until it is reopened. Delete milestone Production while it has tasks. **Expect** refused. Progress after two tasks done: 2 of 5 = 40 %.

### B3 Template

1. On J1, **Save this plan as a template** named `TST-Social Media Pack`. **Expect** 5 tasks, stages Concepts, Production, Delivery, due dates stored as days after the earliest (Moodboard = day 0): 0, 3, 8 (Design), 6 (Captions), 12 (Export).
2. Apply it to **JT** with start date **2027-01-11**. **Expect:**

| Task | Stage | Due |
|---|---|---|
| Moodboard | Concepts | 2027-01-11 |
| Concept options A and B | Concepts | 2027-01-14 |
| Write captions | Production | 2027-01-17 |
| Design 10 posts | Production | 2027-01-19 |
| Export final files | Delivery | 2027-01-23 |

Milestones: Concepts 2027-01-14, Production 2027-01-19, Delivery 2027-01-23. Nobody assigned.
3. Apply again. **Expect** 10 tasks (duplicates; known limit).
4. Save a template from a job with no tasks. **Expect** `CREATIVE_TEMPLATE_EMPTY`.

## C. Quote and invoice (as FIN)

Create the quote on **J1** (customer ACME required):

| Line | Description | Unit | Qty | Unit price |
|---|---|---|---|---|
| 1 | Logo design, 3 concepts and final pack | each | 1 | 12000.00 |
| 2 | Social media post design | post | 10 | 1500.00 |
| 3 | Brand guideline PDF | each | 1 | 8000.00 |

Inclusions: `3 logo concepts, 10 posts, 1 brand guideline PDF.`
Exclusions: `Photography, paid media, printing.`
Included revisions: `2`. Notes: `TST quote for J1.`

**Expect:** DRAFT quote with subtotal **R35 000.00**; job quoted amount R35 000; revisions allowance 2.

1. Create the quote again. **Expect** `CREATIVE_QUOTE_EXISTS` (409).
2. Invoice now. **Expect** `CREATIVE_QUOTE_NOT_ACCEPTED` (409).
3. In Invoicing send the quote and mark it accepted. Invoice **30 %**. **Expect** draft invoice of **R10 500.00** excl VAT (R12 075.00 incl at 15 %), remaining 70 %.
4. Invoice with percent `0` and `101`. **Expect** refused. Invoice "what is left". **Expect** R24 500.00 and billed 100 %.
5. After D finishes and J1 is DELIVERED, **expect** INVOICED.
6. Try creating a quote on a job with **no customer**. **Expect** `CREATIVE_NO_CUSTOMER`. As PRD (no finance) try creating a quote. **Expect** 403.
7. Job J3 quote: one line `Packaging design`, qty 1, price 20000.00, inclusions `3 pack variants`, exclusions `Printing`, included revisions `2`.

## D. Proof and approval

Attachments: `proofs/proof_logo_concept_A_v1.png` (30f796e10529d085…), `proof_logo_concept_B_v2.png` (9c9a56eb12670b15…), `proof_logo_concept_C_v3.png` (f77cc6e5b20347b0…), `proof_brochure_v1.pdf`, `poster_final_A3.jpg`, `web_banner.gif`, `hero_image.webp`, `video/promo_video_v1.mp4`, `promo_video_v2.mov`, `teaser.webm`. Preview image: `previews/preview_small.jpg`.

| # | Step | Data | Expect |
|---|---|---|---|
| 1 | Upload proof (J1, as PRD) | proof_logo_concept_A_v1.png, title `Logo concept A`, preview preview_small.jpg | Version 1; job AWAITING_APPROVAL (if it was IN_PROGRESS or BRIEFING); checksum recorded |
| 2 | Upload B, then C | v2, v3 files | Versions 2 and 3; earlier pending proof superseded |
| 3 | Upload each of: web_banner.gif, hero_image.webp, poster_final_A3.jpg, proof_brochure_v1.pdf, promo_video_v1.mp4, promo_video_v2.mov, teaser.webm | | All accepted. Do this on **J5**, not J1, so J1 keeps its proofs A, B, C |
| 4 | Upload refused files | every file in `invalid/` | All refused with `CREATIVE_FILE_REJECTED` |
| 5 | Set approvers on proof C (as CLS) | mode SEQUENTIAL; 1 Lerato Dlamini; 2 Mandla Nkosi | Staged |
| 6 | Send | | Email to Lerato only; Mandla asked after Lerato approves |
| 7 | Team comment | `Please check the <b>logo</b> spacing & "colours" <script>alert(1)</script>` | Shown as plain text; email escapes it |
| 8 | Client comments (via the emailed link) | name `Lerato Dlamini`; text `Make the logo bigger.`; pin anchorX 0.25, anchorY 0.40 | Pin shown at 25 % across, 40 % down |
| 9 | Video comment (J5, on the mp4 proof, after sending it to Lerato) | text `Cut here`; timecode 2.5 s | Stamped 2.5 s |
| 10 | Client approves (Lerato), then Mandla approves | typed names | After the second: job APPROVED; certificate VERIFIED showing SHA-256 starting `f77cc6e5b20347b0` |
| 11 | Parallel mode (J5, poster proof) | approvers Lerato, Mandla, Aisha, mode PARALLEL | All three emailed at once; approved after all three |
| 12 | Reject (J5, brochure proof) | link reason `Colours are too dark.` | Job to revision; comment saved |
| 13 | Reject with empty reason | | Refused |
| 14 | Approver with invalid email `bad` | | Refused |
| 15 | Cancel **J5**, then use an old link | | Known gap: client can still act. Record result |
| 16 | Certificate on an unapproved proof | | Not available / refused |
| 17 | Deliver J1 (**do this after H**) | after APPROVED | DELIVERED; INVOICED if fully invoiced |
| 18 | Status moves | DELIVER from BRIEFING; APPROVE from IN_PROGRESS; START from DELIVERED | `CREATIVE_INVALID_TRANSITION` (409) each |

Preview too big: upload any proof with `invalid/preview_over_2MB.png` as the preview. **Expect** refused.

## E. Time, cost, freelancers, margin on J2

Create J2 as in 0.4 (budget 10000, quoted 25000, no default rate yet).

| # | As | Step | Data | Expect |
|---|---|---|---|---|
| 1 | PRD | Log time | 2026-11-18, 4.00 h, no rate, `Layout draft` | Hours 4, cost 0, "4 hours with no rate" |
| 2 | FIN | Set default rate | 500 | Saved |
| 3 | PRD | Log time | 2026-11-19, 4.00 h, `Artwork` | Rate 500; cost 2 000.00 |
| 4 | FIN | Other cost | `Location hire`, supplier `TST-Soweto Studios (Pty) Ltd`, 2000.00, 2026-11-20 | Other costs 2 000.00 |
| 5 | FIN | Freelancer | `Mpho Khumalo`, skill `Photographer`, HOURLY, rate 300, currency (blank), notes `Test freelancer` | Created, currency ZAR |
| 6 | FIN | Entry | 2026-11-20, 10 h, `Product shoot`, billable | Not in cost yet |
| 7 | FIN | Approve entry | | Freelancer cost **3 000.00** |
| 8 | any | Read Costing | | Revenue 25 000; staff 2 000; freelancer 3 000; other 2 000; total 7 000; **margin 18 000.00 (72.0 %)**; budget used **70.0 %** |
| 9 | PRD | Read Costing | | `moneyHidden`: hours only (8), unrated hours 4, no money, no freelancer section |
| 10 | PRD | Log time with a rate typed | 2026-11-21, 1.00 h, rate 9999, `Rate ignored` | Entry takes the default 500, not 9999. **Cost now 2 500**; margin 17 500 |
| 11 | PRD | Log non-billable | 2026-11-22, 1.00 h, billable off, `Internal` | Billable 9 h, non-billable 1 h; staff 3 000; margin **17 000**. Note: non-billable still costs |
| 12 | FIN | Foreign freelancer | `Jane Carter`, `Illustrator`, HOURLY, 40, currency `USD`, exchange rate **blank** | **Refused** (needs exchange rate) |
| 13 | FIN | Same with exchange rate | 18.50 | Created |
| 14 | FIN | Entry and approve | 2026-11-22, 10 h `Illustrations` | Freelancer cost +**7 400.00** (400 USD x 18.50) |
| 15 | FIN | Change Jane's exchange rate | 19.00 | Approved entry still 7 400.00 |
| 16 | FIN | Edit approved entry | | `CREATIVE_FREELANCER_ENTRY_APPROVED` (409) |
| 17 | FIN | Reopen the entry, delete it, delete Jane | | Cost back to 3 000 freelancer; Jane removed |
| 18 | FIN | Boundaries | see table below | |
| 19 | FIN | Documents | upload `freelancer/invoice_FL-0001_ZAR.pdf` and `freelancer_timesheet_scan.jpg` to Mpho; try `invoice_FL-0002_USD.pdf` too; then try `invalid/notes.docx`, `invalid/script.svg` | PDF and JPG accepted; docx and svg refused. Download writes an audit event. Keep uploading `invoice_FL-0001_ZAR.pdf` until Mpho holds 20 documents. **Expect** the 21st refused (`CREATIVE_FREELANCER_DOCUMENT_LIMIT`) |
| 20 | FIN | Swap rate type to DAILY with entries | | Refused |
| 21 | FIN | Delete Mpho (has entries) | | Refused |
| 22 | any | Move J2 to INVOICED or CANCELLED then add time or a cost | | `CREATIVE_COSTING_CLOSED` (409) |

### E.18 Boundary values

| Field | Accept | Refuse |
|---|---|---|
| Time hours | 0.01, 8, 24.00 | 0, 0.00, -1, 24.01 |
| Time hourly rate | 0, 500, 100000 | -1, 100001 |
| Other cost amount | 0, 0.01, 100000000 | -0.01 |
| Freelancer hourly units | 0.5, 24 | 0, 24.01 |
| Freelancer daily units | 0.5, 1 | 1.5, 2 |
| Freelancer rate type | HOURLY, DAILY | WEEKLY |
| Freelancer currency | (blank), ZAR, USD with fx | ZARR (4 letters), USD without fx |

## F. Revisions and scope on J3 (BETA)

Prerequisite: J3 has the quote from C.7 (allowance 2). Move J3: START, SEND (upload any proof first), then REVISE three times (use proof uploads between).

| # | Step | Data | Expect |
|---|---|---|---|
| 1 | Revise (1st) | reason `Colour change` | Round 1 |
| 2 | Revise (2nd) | reason `Logo size` | Round 2, 0 left |
| 3 | Revise (3rd) | reason `Extra variant requested` | Round 3 flagged **over allowance**, not blocked |
| 4 | Propose scope change | `Extra pack variant`, description `Fourth colourway`, extra amount 3000.00, extra hours 6 | PROPOSED |
| 5 | Approve ("Client agreed") | | Revenue 20 000 + 3 000 = **23 000**; quote unchanged at 20 000 |
| 6 | Approve again | | `CREATIVE_SCOPE_CHANGE_DECIDED` (409) |
| 7 | Propose another: `Rush fee`, 500.00, hours blank; Reject | | REJECTED; revenue still 23 000 |
| 8 | Propose a third and Withdraw | | WITHDRAWN |
| 9 | Boundary | amount -1; amount 100000001; hours 100001 | Refused |
| 10 | After J3 is DELIVERED | propose a change | `CREATIVE_SCOPE_CLOSED` (409) |
| 11 | As RO | propose | 403 |

## G. Assets and delivery (as PRD)

### G1 Library

| # | Step | Data | Expect |
|---|---|---|---|
| 1 | Create asset | name `TST-Acme Logo`, description `Master logo`, tags `logo, acme, master`, job J1, customer ACME, file `assets/asset_logo_v1.png`, note `First cut` | Version 1, kind IMAGE; checksum 978e6db0219866aa… |
| 2 | Add version | `assets/asset_logo_v2.png`, note `Darker red` | Version 2; version 1 still downloadable and unchanged |
| 3 | Add a PDF as a version of the image asset | `assets/brand_guidelines.pdf` | `CREATIVE_ASSET_KIND_MISMATCH` |
| 4 | Create asset 2 | name `TST-Acme Brand Guidelines`, tags `guidelines`, file brand_guidelines.pdf | Kind DOCUMENT |
| 5 | Search | text `logo`; tag `master`; kind VIDEO | First two find asset 1; VIDEO finds nothing |
| 6 | Create with `invalid/fake_image.png`, `script.svg`, `real_png_named.jpg` | | Refused |
| 7 | Delete asset 2 | | Hidden from the list; files remain |

### G2 Deliverables on J1

Upload `proofs/proof_brochure_v1.pdf` and `video/promo_video_v1.mp4` as deliverables with notes `Final brochure` and `Final video`. Download both. **Expect** audit event per download.

### G3 Delivery package

| Field | Value |
|---|---|
| Title | TST-Acme Final Files |
| Message | `Here are your final files. The link expires in 7 days.` |
| Expires in days | 7 |
| Deliverables | the two above |
| Asset versions | TST-Acme Logo v1 and v2 |
| Recipient | Lerato Dlamini, lerato.dlamini@acme-foods.example |
| Send email | on |

**Expect** a link and an email. Open it in a private window: 4 files; download each; counts 1 each.

| # | Step | Expect |
|---|---|---|
| 1 | Extend 30 | Expiry 30 days from now |
| 2 | Withdraw, then open the link | 410 `CREATIVE_DELIVERY_REVOKED`; extend now refused |
| 3 | Edit the token (change one character) | 404 |
| 4 | Create a package with 0 files | `CREATIVE_DELIVERY_EMPTY` |
| 5 | Days 0, 91 | `CREATIVE_DELIVERY_DAYS_INVALID` |
| 6 | Send with no recipient email | `CREATIVE_DELIVERY_NO_EMAIL` |
| 7 | 51 files (API only, send 51 ids) | `CREATIVE_DELIVERY_TOO_MANY` |
| 8 | Expired link (set days 1 and wait, or edit the expiry in the database) | 410 `CREATIVE_DELIVERY_EXPIRED`; extend reopens it |

## H. Client page on J1 (as CLS)

Prerequisite: J1 is APPROVED from D10. Upload proof v4 (`proofs/proof_brochure_v1.pdf`) and proof v5 (`proofs/hero_image.webp`), each with **one** approver (Lerato Dlamini) and send both, so there are two proofs each waiting on exactly one person (uploading to an APPROVED job is allowed). Step 4 approves v4; step 7 asks for changes on v5.

| # | Step | Data | Expect |
|---|---|---|---|
| 1 | Create | days 30, actions off, show comments on | Link made |
| 2 | Open in a private window | | Company, `JOB-` reference, title, status, due date, progress, milestones, revisions, proofs, delivery, quote number, status and total (R35 000 excl), invoice once not a draft. **No** notes, costs, margins, rates, hours, tasks, assignee names |
| 3 | Approve from the page with actions off | name `Lerato Dlamini` | 403 `CREATIVE_PORTAL_ACTIONS_OFF` |
| 4 | Switch actions on; approve a single-approver proof | name `Lerato Dlamini` | Approved; job APPROVED |
| 5 | Approve with empty name | | `CREATIVE_PORTAL_NAME` |
| 6 | Request changes with empty reason | | `CREATIVE_PORTAL_REASON` |
| 7 | Request changes | reason `Please make the logo larger.` | Job to revision; no numbered round (known limit) |
| 8 | Proof with several approvers | | Page says each uses their own link |
| 9 | Comments off | | Comment history hidden |
| 10 | New link | | Old address 410 `CREATIVE_PORTAL_REVOKED` |
| 11 | Days 0 and 366 | | `CREATIVE_PORTAL_DAYS` |
| 12 | Withdraw | | 410 |
| 13 | Edit the proof id in the file address to a proof of J2 or company B | | 404 |
| 14 | Expiry (set 1 day and wait, or move the expiry back in the database) | | 410 `CREATIVE_PORTAL_EXPIRED` |
| 15 | Hit the page more than 120 times in a minute (a curl loop) | | 429 `RATE_LIMITED` |

## I. Retainers (as FIN)

First log hours on the jobs (as PRD, any rate; rate does not matter for retainers):

| Job | Date | Hours | Description |
|---|---|---|---|
| J4 | 2026-10-05 | 8 | October posts A |
| J4 | 2026-10-19 | 7 | October posts B |
| J4 | 2026-11-03 | 10 | November posts A |
| J4 | 2026-11-10 | 8 | November posts B |
| J4 | 2026-11-24 | 8 | November posts C |
| J4 | 2026-12-01 | 3 | December kickoff |
| J4b | 2026-11-05 | 14 | Beta November content |

Retainer 1:

| Field | Value |
|---|---|
| Customer | ACME |
| Title | TST-Acme Social Retainer |
| Monthly fee | 10000.00 |
| Included hours | 20 |
| Overage rate | 500.00 |
| Start | 2026-09-01 |
| End | (blank) |
| Notes | `Test retainer` |

Retainer 3 (for step 3): customer ACME, title `TST-Acme Second Retainer`, fee 1000.00, start 2026-09-01.

Retainer 2: customer BETA, title `TST-Beta Content Retainer`, fee 5000.00, included hours 10, overage rate **blank**, start 2026-09-01.

| # | Step | Expect |
|---|---|---|
| 1 | Link J4 to retainer 1; link J4b to retainer 1 | J4 ok; J4b refused (`CREATIVE_RETAINER_CUSTOMER_MISMATCH`) |
| 2 | Link J4 to retainer 2 | Refused (customer mismatch). Link J4b to retainer 2: ok |
| 3 | With J4 on retainer 1, link J4 to retainer 3 | `CREATIVE_RETAINER_JOB_TAKEN` |
| 4 | Bill 2026-09 (retainer 1) | Draft invoice R10 000.00 (0 hours) |
| 5 | Bill 2026-10 | R10 000.00 (15 h, under allowance) |
| 6 | Bill 2026-11 | Lines R10 000.00 and **R3 000.00** (26 h, 6 over x R500); total excl R13 000.00; with 15 % VAT R14 950.00 |
| 7 | Bill 2026-11 again | `CREATIVE_RETAINER_PERIOD_BILLED` (409) |
| 8 | Bill 2026-12 | `CREATIVE_RETAINER_PERIOD_OPEN` (409, month not finished) |
| 9 | Bill 2026-08 | `CREATIVE_RETAINER_PERIOD_OUTSIDE` (before the start) |
| 10 | Bill `2026-13` and `abc` | `CREATIVE_RETAINER_PERIOD_INVALID` |
| 11 | Retainer 2, bill 2026-11 | Only R5 000.00 (14 h, 4 over, **no overage rate**: shown, not charged) |
| 12 | Create with end before start | `CREATIVE_RETAINER_DATES` |
| 13 | Add 2 more hours to J4 on 2026-11-28, view | Billed month keeps its figures; the 2 h are not billed |
| 14 | Retainer fee -1, fee 100000001, included 10001 | Refused |

## J. Reports and overview (as FIN)

Create four jobs, set the default rate where stated, log time, add costs and freelancers, and set the quoted amount by typing it. Titles carry the prefix `TST-REP`.

| Key | Title | Customer | Type | Quoted | Default rate | Time (rate 500) | Other cost | Freelancer (approved) |
|---|---|---|---|---|---|---|---|---|
| R1 | TST-REP1 Acme Brand Refresh | ACME | BRANDING | 40000 | 500 | 24 h on 2026-11-12 | 3000 `Printing proofs` | none |
| R2 | TST-REP2 Acme Social Pack | ACME | SOCIAL_MEDIA | 15000 | 500 | 12 h on 2026-11-13 | none | `Mpho Khumalo` HOURLY **200**, 10 h on 2026-11-14 = 2000 |
| R3 | TST-REP3 Beta Catalogue Shoot | BETA | PHOTOGRAPHY | 20000 | 500 | 20 h on 2026-11-15 | 14000 `Photographer and location` | none |
| R4 | TST-REP4 Beta Quick Fix | BETA | OTHER | (none) | (none) | 2 h on 2026-11-16, **no rate** | 500 `Stock images` | none |

Expected rows (group by **JOB**):

| Job | Revenue | Cost | Margin | Margin % | Notes |
|---|---|---|---|---|---|
| R1 | 40 000.00 | 15 000.00 | 25 000.00 | 62.5 % | |
| R2 | 15 000.00 | 8 000.00 | 7 000.00 | 46.7 % | of which freelancers 2 000.00 |
| R3 | 20 000.00 | 24 000.00 | **-4 000.00** | -20.0 % | **loss** flagged |
| R4 | none | 500.00 | none | none | "no quote"; **2 hours with no rate**, no cost for them |

Group by **CLIENT** (only if these are the only jobs in the period, otherwise read these rows): TST-Acme Foods revenue 55 000.00, cost 23 000.00, margin 32 000.00; TST-Beta Outdoor Gear revenue 20 000.00, cost 24 500.00, margin -4 500.00. All four: revenue 75 000.00, cost 47 500.00, margin 27 500.00.

| # | Step | Expect |
|---|---|---|
| 1 | Run by JOB, CLIENT, TYPE | Rows as above; by TYPE the four types each show their job. Ignore the other TST jobs in the totals; job JX adds R1 000 revenue |
| 2 | Export CSV with job JX in range (title `=SUM(1+1)`) | The title cell is quoted so a spreadsheet does not evaluate it |
| 3 | from 2026-12-31 to 2026-01-01 | `CREATIVE_REPORT_RANGE` |
| 4 | Range of 6 years | `CREATIVE_REPORT_RANGE` |
| 5 | `groupBy=SERVICE` | `CREATIVE_REPORT_GROUP` |
| 6 | Cancel R4; re-run | R4 gone from the report |
| 7 | Overview | Counts match what you did. Propose one scope change and leave it: it shows under scope changes to decide. Active retainers 3 if retainer 3 exists (fees R16 000), else 2 (R15 000). Months ready to invoice: retainer 2 has 2026-09 and 2026-10 unbilled, so expect at least 2 (inferred from the rule; record what it shows) |
| 8 | As PRD | Overview and Reports not in the menu; endpoints 403 |

## K. Roles (as ADM)

| # | Step | Expect |
|---|---|---|
| 1 | New company registration (use a throw-away company) | Roles PRODUCER, CLIENT-SERVICE, FINANCE exist, nobody holds them |
| 2 | Assign PRD = PRODUCER | Can create a job, upload a proof, plan; **cannot** create an enquiry (403), cannot see Overview, Retainers, Reports, Costing money |
| 3 | Assign CLS = CLIENT-SERVICE | Can create an enquiry and save a brief; **cannot** create a job or upload a proof (403) |
| 4 | Assign FIN = FINANCE | Overview, Reports, Retainers, quote, invoice, rate, costs, freelancers; cannot create a job |
| 5 | RO (READ only) | Can open everything non-financial; any change 403 |
| 6 | Give a person both PRODUCER and CLIENT-SERVICE | Can do both |
| 7 | Rename PRODUCER to `TST-PRODUCER-2` | Allowed; access unchanged |
| 8 | Clone PRODUCER as `TST-Producer Copy` | Same permissions; held by nobody |
| 9 | Delete a role held by a user | Refused |
| 10 | Delete the clone | Allowed |
| 11 | Rename ADMIN; delete ADMIN; name a role `ADMIN` | Refused |
| 12 | Grant a permission you do not hold | Refused |
| 13 | Role named `producer` when `PRODUCER` exists (case) | Refused as a duplicate |

## L. Isolation (company A user, company B ids)

1. As ADM-B create JB and upload `proofs/proof_logo_concept_A_v1.png` to it; note JB's job id and the proof id.
2. As PRD (company A) call, with **J1's id in the path and B's proof id**: proof file, certificate, comments, approvers, send. **Expect 404 for each.**
3. With B's job id directly (job, plan, costing, freelancers, scope, delivery, portal, brief): **404** each.
4. Create a job in A with B's customer id. **Expect** `CREATIVE_CUSTOMER_NOT_FOUND`.
5. Link a retainer in A to B's job id. **Expect** 404.
6. Swap an A task id into a time entry on a different A job. **Expect** not found.

## W. Workload

Create these tasks on **JW** (milestone optional). Run with weeks 4, hours per week 40 on Wed 2 Dec 2026 (weeks: 30 Nov, 7 Dec, 14 Dec, 21 Dec).

| Title | Assignee | Due | Estimate |
|---|---|---|---|
| TST-W1 Design hero | PRD | 2026-12-03 | 20 |
| TST-W2 Design inner pages | PRD | 2026-12-04 | 25 |
| TST-W3 Client call prep | CLS | 2026-12-03 | 8 |
| TST-W4 Copy edit | CLS | 2026-12-10 | 16 |
| TST-W5 Late artwork fix | CLS | 2026-11-30 | 6 |
| TST-W6 Someday task | PRD | (none) | 4 |
| TST-W7 Unestimated task | PRD | 2026-12-08 | (none) |
| TST-W8 Source stock images | (unassigned) | 2026-12-09 | 5 |
| TST-W9 Plan 2027 shoot | CLS | 2027-02-01 | 10 |

**Expect:**

| Person | Week 1 | Week 2 | Late | Later | No date | Other |
|---|---|---|---|---|---|---|
| Thandi (PRD) | **45 h (112.5 %), over capacity** | 0 | 0 | 0 | 4 | 1 task with no estimate |
| Sipho (CLS) | 8 h (20 %) | 16 h (40 %) | 6 | 10 | 0 | |
| Unassigned (last row) | 0 | 5 | | | | |

Boundary: weeks 0 and 9 give `CREATIVE_CAPACITY_WEEKS`; hours per week 0 and 169 give `CREATIVE_CAPACITY_HOURS`. Mark W1 DONE: Thandi week 1 becomes 25 h and she is no longer over capacity.

## Z. Clean-up

Delete the TST- jobs (soft delete), withdraw all client links, remove the TST roles and the TST customers. Files remain stored (known limit).

## Attachments index

See `MANIFEST-sha256.txt` in the zip for full SHA-256 values. The certificate for an approved proof must show the same checksum as the file you uploaded; compare with `sha256sum` on the file.

| File | Type | Used in |
|---|---|---|
| valid/proofs/proof_logo_concept_A_v1.png, B_v2, C_v3 | PNG 1200x800 | D, L |
| valid/proofs/poster_final_A3.jpg | JPG | D |
| valid/proofs/web_banner.gif | GIF | D |
| valid/proofs/hero_image.webp | WebP | D |
| valid/proofs/proof_brochure_v1.pdf | PDF, 3 pages | D, G |
| valid/video/promo_video_v1.mp4, promo_video_v2.mov, teaser.webm | video, 3 to 5 s | D, G |
| valid/previews/preview_small.jpg | JPG preview | D |
| valid/assets/asset_logo_v1.png, v2.png | PNG | G |
| valid/assets/brand_guidelines.pdf | PDF | G, B |
| valid/freelancer/invoice_FL-0001_ZAR.pdf, invoice_FL-0002_USD.pdf | PDF | E |
| valid/freelancer/freelancer_timesheet_scan.jpg | JPG | E |
| invalid/fake_image.png | text named .png | D, G |
| invalid/real_png_named.jpg | PNG bytes named .jpg | D, G |
| invalid/script.svg, page.html | SVG, HTML | D, E, G |
| invalid/installer.exe | program | D |
| invalid/notes.docx, archive.zip | not allowed | D, E |
| invalid/fake_pdf.pdf, fake_video.mp4 | text named pdf, mp4 | D, E |
| invalid/empty.png | zero bytes | D |
| invalid/too_big_51MB.png | 51 MB over the 50 MB limit | D |
| invalid/preview_over_2MB.png | 2.4 MB preview, over 2 MB | D |
