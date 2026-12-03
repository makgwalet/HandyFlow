# Recruitment Agency: client portal, candidate portal and the interview reply link

Three outside audiences use the module. None can see the agency's screens.

## 1. Client portal

**For**: a hiring manager or HR contact at a client company.
**Address**: `/recruitment-agency/portal/login`.

### Getting access
1. The agency opens the client → **Portal Access** → invites an email address.
2. The contact follows the emailed link (`/recruitment-agency/portal/auth/accept-invite`), registers with a name and password, and signs in. Registration is rate limited (5 per hour per address range).
3. The grant ties that login to that client. The agency can revoke it at any time; access stops on the next request.

### What the client can do
| Tab or action | Detail |
|---|---|
| Requisitions | The client's own roles with status and number of candidates in the pipeline |
| Candidates on a role | Name and stage of each candidate put forward. **Give feedback** on each: Proceed / Hold / Not for us, optional rating 1–5, comment (required for "Not for us"). The client sees what it said last. The agency's email address gets a short email |
| Timesheets | Shown only when there are weeks waiting. Each submitted week for the client's temps: hours per day and the recruiter's note. **Confirm hours**, or **Something is wrong** with a comment. The answer can change until the agency approves the week |
| Invoices | The client's invoices (placement fees and temp staffing) |

### What the client never sees
Internal notes, scores, screening notes, other clients' data, the candidate pool, candidate contact details, pay rates, bill rates and timesheet amounts, assessments.

### Behaviour worth knowing
- Feedback is a history: it can be added to but not edited. Feedback does not move or reject the candidate; the recruiter decides.
- A disputed timesheet cannot be approved by the agency until it is corrected and resubmitted.
- No email is sent to the client when a week is submitted; they see it when they sign in.
- The portal is not blocked when the agency's module subscription ends (known gap F13).

## 2. Candidate portal

**For**: a candidate the agency has invited.
**Address**: `/recruitment-agency/candidate-portal/login`.

### Getting access
1. The agency opens the candidate → **Portal**. The invite goes to the email on the candidate record, lasts 7 days, and **only that address can accept it**. One live invite per candidate. Do-not-contact candidates cannot be invited.
2. The candidate registers from the link (or signs in and accepts if they already have a portal login).
3. A candidate who works with several agencies sees each as a separate grant.

### What the candidate can do
| Area | Detail |
|---|---|
| My details | Phone, current title and employer, highest qualification, years of experience, skills, short "about you", town, province, willing to relocate, how soon they can start, expected pay per month, right to work (with permit end date), profile link (must start `https://` or `http://`). Saves the whole form: an empty field is cleared. Name, email, the agency's notes, status and source cannot be changed |
| Consent | Agree to or withdraw "keep my details" and "send my details to clients" (recorded as `ONLINE` with the wording version shown). A candidate cannot withdraw a consent that is not theirs |
| Open roles | Only roles the agency switched on, showing title, location, type and the agency's short text: never the client, salary or the agency's description. **Apply** needs valid "keep my details" consent, an open and shown role, no earlier application |
| My applications | Plain statuses: Under review, Put forward to the employer, Not progressed, Withdrawn. No scores, notes or client names. Can withdraw until finished |
| My CV | Upload or replace (PDF or Word, up to 10 MB); logged like an agency upload |
| My data | Download a file of the data held |
| Erase my details | Request erasure; the agency completes or refuses with a reason the candidate sees |

The agency receives an email (to the Agency settings email) when a candidate applies; the candidate gets a confirmation. A mail failure never undoes the application.

## 3. Interview reply link (no login)

**For**: a candidate who received an interview email, reminder or SMS.
**Address**: `/interview-reply/<token>`; the API is `GET` and `POST /api/v1/recruitment-agency/public/interview-reply/{token}`.

| Aspect | Behaviour |
|---|---|
| Credential | The secret token in the link. It is generated per interview, not guessable. Unknown, short or erased tokens all return the same 404 |
| Page | Shows the candidate their own interview: role, date and time, how, who with. Never the client |
| Opening the page | **Changes nothing.** Mail scanners open links, so only the two buttons (Confirm, Decline) answer |
| Answering | Candidate confirms or declines with an optional note; may change the answer until the interview starts |
| Agency sees | "Candidate confirmed" / "Candidate cannot make it" with the note, or "No answer yet" on the interview; each answer is also logged in the candidate's messages. **A decline emails the agency**; the interview is not changed |
| Rescheduling | Moving the interview clears the answer so the candidate confirms the new time |
| Protection | Rate limited; no personal data beyond the interview; answer has no automatic effect |
| Needs | `app.frontend.url` set, otherwise emails and texts go out **without** the link |
