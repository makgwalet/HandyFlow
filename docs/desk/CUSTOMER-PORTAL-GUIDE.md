# Customer portal guide

What a customer can do with a company's Desk **without signing in or having an account**, and what to tell them. Use this page as the source for your own "how to get support" instructions. The wording in quotes is what the pages say today (2026-12-02). Technical detail is in [API-REFERENCE.md](API-REFERENCE.md) section 6 and [SECURITY-AND-PRIVACY.md](SECURITY-AND-PRIVACY.md) section 4.

## 1. The pages

All addresses are on your HandyFlow web address. Replace `<company>` with the company's address part shown in Desk, Settings, Customer portal.

| Page | Address | What it is for |
|---|---|---|
| Log a support request | `/support/new/<company>` | "How can we help?": a form for a plain request |
| Choose a service | `/support/catalogue/<company>` | "What do you need?": pick a service and fill in its short form |
| Knowledge base | `/support/kb/<company>` | Search and read help articles before asking |
| Your request | `/support/<ticket link>` | Follow one request, reply, add files, rate it |

Only the first three should be published. The fourth address is private to the customer (it is the secret that lets them manage their request).

## 2. Asking for help

### 2.1 The request form
The customer enters:
- **Name** and **email or phone** (so the team can reach them; give an email to receive replies and the tracking link);
- **Subject**, and **What happened?** (the description);

Fields marked * are required. As they type a subject, up to three matching help articles may appear; they can read one and not send a request at all. On sending, the page shows **"We have your request"** with a **reference** (for example `HD-2026-000123`) and a **"Track your request"** link. **"Keep the link below to follow progress and reply. Anyone with the link can see this request."**

What the customer cannot do: choose a priority, type, assignee or any internal setting; the team decides those. Every request starts at normal priority.

### 2.2 The service catalogue
The page lists services your company has marked "show on the customer page" (no approver names or internal settings are shown). The customer picks one, answers its questions (required ones are marked; the same checks run in the browser and on the server), and sends. If the service needs approval the page says so: **"This request needs approval before work starts. We will email you when it has been decided, if you gave an email address."** They get a reference and a tracking link as above.

### 2.3 Limits
To protect the service, requests are limited per connection (for example 20 submissions an hour). A customer who hits a limit sees a plain message and can try again later.

## 3. Following a request

Opening the link shows:
- the **status** in plain words;
- the **conversation**: the customer's own messages and the team's public replies. Internal notes are never shown. ("No messages yet." until someone writes.)
- **files** the team has chosen to share, and the customer's own uploads;
- a **reply box**, a **file** control, and (after resolution) a **rating** card.

If the link is wrong or old the page says **"We could not find that request. Please check the link in your email, or ask the support team to resend it."**

### 3.1 Replying
The customer types a reply (optionally their name). What happens next depends on the request:

| The request is | Result for the customer |
|---|---|
| Open, in progress, waiting on someone else | Reply added to the conversation |
| Waiting on the customer | Reply added and work resumes |
| Recently resolved (within the company's reopen window, default 7 days) | Reply added and the request is reopened |
| Resolved long ago, or closed | The page says: **"This request is closed. If you reply below, we will open a new follow-up request linked to it."** A new request is created with its own reference, and the customer sees **"View the follow-up request"** |

Sending the identical reply twice within two minutes is treated as one.

### 3.2 Replying by email
If the company has set up email replies, each email from the team carries a reply address and a line saying the customer may simply reply to the email. The reply joins the conversation exactly as if typed on the page (and reopens or starts a follow-up by the same rules). Only the person holding the email can answer into the request, because the address contains the ticket's secret. Automatic replies (out of office) and quoted earlier messages are ignored; attachments on email replies are not imported; send files through the page instead.

### 3.3 Adding files
Customers can attach files to an **open** request: PDF, PNG, JPEG, Word or Excel, **up to 5 MB each, at most 10 per request**. Each file is checked on upload and may be refused (for example a program renamed to look like a PDF, or a file the virus scanner flags). Files the team shares appear on the page and always download rather than open in the browser. The customer cannot see files the team has not shared.

### 3.4 Rating
Once resolved or closed, the page asks **"How did we do?"**: a score of 1 to 5 and an optional comment (up to 1,000 characters). One rating per request; the customer can change it. The "resolved" email contains links 1 to 5; clicking one opens the page with that score ready, and the customer confirms it (nothing is saved by the click alone).

## 4. The help articles

`/support/kb/<company>` lets anyone search and read **published, customer-readable** articles. Each has "Did this answer your question?" (yes or no). Drafts, archived articles and staff-only articles are invisible to customers, as though they did not exist. Articles are plain text.

## 5. What customers are told by email

| When | Email to the customer |
|---|---|
| A team member replies | The reply, with the tracking link (and reply-by-email address if set up) |
| Request resolved | Notice with the rating links |
| Catalogue request decided (approved or declined) | The decision, if they gave an email address |

They receive no email if they gave no address; the tracking link is then their only way back. The page tells them to keep it.

## 6. Privacy notes to share with customers

- Anyone with the tracking link can read and reply to that request. Do not forward it or post it publicly.
- The request and its replies are stored by the company in HandyFlow. Your privacy notice should say what you keep and for how long (Desk has no automatic deletion; see [SECURITY-AND-PRIVACY.md](SECURITY-AND-PRIVACY.md) section 8).
- Do not ask customers to send passwords, ID numbers or card details in a request or file.

## 7. A short script for your website

> **Need help?** Log a request at *(your /support/new link)* or browse our help articles at *(your /support/kb link)*. You will get a reference number and a private link to follow progress and reply. Please keep the link private. You can also reply to any email we send you.

(Remove the last sentence unless email replies have been set up.)

## 8. Troubleshooting for the team

| Customer says | Likely cause | What to do |
|---|---|---|
| "I never got the email" | No email on the request, or it went to spam | Check the requester email on the ticket's Details; copy the tracking link (link icon in the ticket header) and send it by another route |
| "The link says not found" | Mistyped or incomplete link | Resend the link from the ticket |
| "I can't submit, it says too many requests" | Hit the per-connection limit | Wait an hour, or submit from another connection; if many customers see it at once, see the proxy warning in [OPERATIONS-RUNBOOK.md](OPERATIONS-RUNBOOK.md) |
| "I replied and got a different reference" | The request was closed or past the reopen window, so a follow-up was created | Explain the follow-up; both are linked |
| "My file was rejected" | Wrong type, too big, too many, or flagged by the scanner | Ask for PDF, image, Word or Excel under 5 MB |
| "I can't rate" | The request is not resolved yet | Rating opens on resolution |
