# Recruitment Agency: design decisions and glossary

## 1. Decisions

| # | Decision | Reason | Revisit when |
|---|---|---|---|
| D1 | **Candidate, application, submission (placement) are separate records** | Being considered, being put forward, and being placed are different facts with different evidence | – |
| D2 | **Pure rule classes** (no Spring, no DB) for validation, transitions, scoring, formatting | Fast, exact unit tests; copy of the Recruiter module's proven pattern | – |
| D3 | **Roles are shown only to invited candidates**, never on a public page | Privacy and control; easy to widen | Agency wants a public job board |
| D4 | **Own invoice and payment tables**, posting journals directly | Original design; replacing it is large and risky | Shared Invoicing module can carry agency fee types |
| D5 | **Do not collect ID number, date of birth, race, gender, marital status** | POPIA minimality; not needed to match | A client or law requires it (collect in the employer's system) |
| D6 | **Nothing automatic changes a stage** (fail, "no", reject feedback) | The recruiter owns the decision; avoids discriminatory automation | – |
| D7 | **Consent is append-only**, withdrawn with a reason | Evidence | – |
| D8 | **Fee % and guarantee days frozen on the placement**, with the source | Explainable later even if the agreement changes | – |
| D9 | **Amounts frozen at approval** for temp weeks | Changing rates must not rewrite history | – |
| D10 | **Sunday and holiday hours do not count towards the overtime threshold** | The premium already pays for them | Lawyer or a bargaining council says otherwise |
| D11 | **Premium multipliers are per assignment**, not hard-wired | BCEA has exceptions; contracts differ | – |
| D12 | **Client confirmation of temp hours is evidence, not a requirement** | Agency stays in control; a client that never answers must not block pay | Agencies want it required |
| D13 | **Public interview reply: GET changes nothing, POST answers** | Mail scanners open links | – |
| D14 | **A decline notifies the agency but does not change the interview** | Recruiter decides to move or cancel | – |
| D15 | **Interview criteria stored as text lines `score|name`** | Avoids JSON/Hibernate mapping risk for a small list | Criteria need querying |
| D16 | **Erasure clears personal data and keeps rows** | Accounting and reports stay whole | Legal says otherwise |
| D17 | **Reports are computed in memory** | Simple; agencies are small | An agency exceeds a few thousand records |
| D18 | **CV reading uses plain pattern rules inside the platform** | A CV never leaves the system; no outside service | OCR or a model is acceptable |
| D19 | **Module key stays `recruitmentagency`** | Entitlement is keyed on it | A catalogue-wide rename |
| D20 | **Shared saved searches** across the agency | A team works the same pool | Personal searches are asked for |
| D21 | **Skill keys stored on the candidate** (whole skill and each word, synonyms folded) | Whole-skill search without a skills table | Skills become a fixed catalogue |
| D22 | **The Recruiter module is not imported** | Module boundary (Spring Modulith) | – |

## 2. Glossary

| Term | Meaning |
|---|---|
| Agency | The tenant: a private employment agency |
| Client | A company the agency recruits for |
| Role / requisition | An open position at a client |
| Candidate | A person in the agency's pool |
| Application | A candidate being considered for a role (APPLIED → SCREENING → SHORTLISTED) |
| Submission | Putting a shortlisted candidate forward to the client; creates a placement |
| Placement | A candidate put forward to a client for a role, through offer and placement; carries the fee |
| Mark placed | The action that sets the placement to PLACED, stores the salary and fee |
| Guarantee | The period after placement in which the agency replaces or refunds if the hire fails |
| Replacement search | A new role opened for the same job after a failed guarantee; the replacement carries no fee |
| Agreement | Commercial terms with a client (terms of business, retainer, exclusive or contingent mandate) |
| In force | An active agreement within its dates |
| Consent | A candidate's recorded permission for a purpose (keep details; send to clients) |
| Do not contact | Candidate status that blocks every email, text, booking, invite and submission |
| Erased | A candidate whose personal details were removed; rows stay |
| Evidence | The platform's file store (CVs, signed copies, assessment files, logos) |
| PEA | Private employment agency (Employment Services Act registration) |
| TES | Temporary employment service |
| Temp / assignment | A candidate working for a client on an hourly basis through the agency |
| Pay rate / bill rate | Hourly amount the temp earns / the client is charged |
| Overtime threshold | Hours per week after which overtime rates apply (default 45) |
| Premium | Sunday or public-holiday multiplier |
| Week (timesheet) | Monday to Sunday, one per assignment |
| Frozen | Stored at the moment of a decision and never recomputed |
| Schedule | The PDF listing temp hours day by day for a temp invoice |
| Grant | The link between a portal login and a client or candidate |
| Portal user | A login for the client or candidate portal |
| Lease | Shared lock so only one app instance runs a scheduled job |
| SAST | South African Standard Time (Africa/Johannesburg, UTC+2) |
| POPIA | Protection of Personal Information Act |
| BCEA | Basic Conditions of Employment Act |
| EEA | Employment Equity Act |
| ESA | Employment Services Act |
| UAT | User acceptance testing |
