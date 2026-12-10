# 17 — External Audit: guide for the audited business and for the external auditor

# Part 1 — The business being audited

Menu: **External Audit** (`/external-audit`). Sections: Overview, Auditors & audit firm, From your auditors, Shared with auditors, Requests & queries, Audit pack, Engagements. Your permissions decide what you can do (14 §2).

**Principle:** an auditor sees nothing until you invite them, and then only what you share, only while their access and your engagement are live. You can end access at any moment.

## 1. Invite an auditor (needs `EXTERNAL_AUDIT_INVITE`)

1. Auditors & audit firm → **Invite auditor**: email, how long they have access (days; default 90, maximum 366), and an optional scope note. You can limit them to one of your engagements.
2. The auditor gets an email with a link valid for **7 days**. If it is lost, use **Send invite again** (a new link, shown to you as well).
3. The list shows each auditor's status (pending, active, revoked), when access ends, and when they were **last seen**.
4. **Change end date** (1 to 366 days from today) or **Revoke** at any time.

## 2. Link your audit firm (needs `EXTERNAL_AUDIT_INVITE`)

An audit firm that uses Auditor Practice can be linked to your business, with your consent.

- **Firm starts it**: the firm gives you a one-time code (12 characters, works once, within 7 days). Auditors & audit firm → **Audit firms linked to your business** → enter the code, check the firm name shown, choose days (1 to 366, default 90) and an optional scope note, accept.
- **You start it** (0619): create an invite for your firm to accept.
- A link **shares nothing by itself**. The firm reads only what you have shared and, where you allow it, receives requests and sends documents.
- Per link you can **stop documents** or **stop requests** and you can **end the link** (a reason is needed). You keep what you were sent.
- If a wrong code is entered 10 times within an hour for your business, further code entry is refused for the rest of that hour.

## 3. Decide what an auditor can see (needs `EXTERNAL_AUDIT_SHARE`)

Shared with auditors → choose an item and a reason:

| Item | Who can share it | Notes |
|---|---|---|
| Evidence | External audit share permission | Files can be shared only through the exception they belong to (no general evidence list yet) |
| Control exceptions | Same | Open and resolved |
| Internal Audit findings | Internal Audit's own share permission, one finding at a time | Only CLOSED findings; the auditor sees a narrow view without owner, creator or source exception. A finding can be limited to one of your external audit engagements, which must exist and not be completed or archived |

**Withdraw** a share at any time; the history is kept. One live share per item. A share can be limited to one engagement; "share with one engagement only" is available (0631).

## 4. Answer requests and queries (needs `EXTERNAL_AUDIT_MANAGE`)

- **Requests** (`ER-0001` per business). Raised by your staff or the auditor with a due date and priority. Open → you **submit files** (or mark **not available** with a reason) → the auditor **approves** or **sends back**. Each answer is a round and stays on record. Comments run through the request. You can cancel your own.
- **Queries** and review notes: the auditor raises a question about an invoice, payment, journal entry or other item. You answer, they follow up, resolve or withdraw.
- Files you attach come from the platform's evidence module.
- Overdue and due-soon requests show on the Overview.

## 5. Engagements (needs `EXTERNAL_AUDIT_ENGAGEMENT_MANAGE`)

Create the business's own record of an audit: name, firm name (free text), period, entities in scope. **Start** (access works only while ACTIVE), **Complete**, **Archive**. The **manifest** lists what was in scope and shared. Starting an engagement changes who can see what, so check scope first.

## 6. From your auditors (0620)

Documents your linked firm sent: engagement letter, representation letter (for you to sign), audit report. Open one to read it. **Acknowledge receipt** confirms you got it; it is **not a signature**. Signing a representation letter is recorded by the firm when it receives it.

## 7. Audit pack

The financial audit pack builder gathers what is needed for the auditor's request. Use it with the dashboard. (This pack is built from the business's own data; nothing in it is supplied by the firm.)

## 8. What you cannot do here

You cannot see the firm's workpapers, notes, risk assessments or file. You cannot edit a document the firm released. The firm cannot see anything you did not share.

---

# Part 2 — The external auditor (portal)

Address: `/auditor/portal`. You sign in with your own portal account, separate from any HandyFlow business login.

## 1. First access
1. Open the invitation email (link valid 7 days). Choose a password and register.
2. If you already have an account (another client invited you before), **log in instead**: accepting a further invite attaches the new business to your account.
3. Home lists every business that currently gives you access, with business names.

## 2. Inside a business
Select a business. You can:

| You can see | Condition |
|---|---|
| Evidence the business shared | Live share only |
| Control exceptions it shared | Live share only |
| Internal Audit findings it shared | Closed and shared, and for your engagement if limited |
| Requests and queries | Always, for your grant |

| You can do | How |
|---|---|
| Raise an evidence request | Description, priority, due date |
| Approve or send back an answer | With a reason when sending back |
| Comment and cancel | On your own request |
| Raise a query or review note | About an invoice, bill, payment, journal entry, evidence, request, account or other |
| Follow up, resolve or withdraw a query | |
| Download a file sent in answer to a request | |

## 3. Limits of your access
- Read-only for business records. You cannot edit or delete anything the business holds.
- Access ends on the grant date, when the business revokes it, or (if limited to an engagement) when that engagement stops being ACTIVE.
- Every view and action is recorded in the business's audit trail.
- Wrong or expired invite links give the same message ("This invite link is invalid").

## 4. If something does not work
| Symptom | Likely cause | Who fixes |
|---|---|---|
| Invite link invalid | Older than 7 days, used, or replaced by a resend | Business sends again |
| Cannot see a business | Grant expired or revoked, or engagement not ACTIVE | Business |
| Cannot see an item | Not shared, withdrawn, or shared to a different engagement | Business |
| Cannot sign in | Wrong email or password. No reset flow is documented for the portal. | See 22 L-11 |
