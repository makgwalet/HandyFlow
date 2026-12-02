# Platform inbox: API contract for the admin screen

For whoever builds the HandyFlow admin app screen for the support inbox. The backend was delivered in patch 0285 (see section 24 of `DESK-AUDIT-2026-12-02.md`); this page says exactly what the screen can call and what comes back. It was written from the controller and DTO source, not from a running server, so check one call of each kind against a real environment before building on it.

## 1. Basics

- **Base path:** `/api/v1/admin/inbox`
- **Sign-in:** the platform admin's own token (the same one the rest of the admin app uses), as `Authorization: Bearer <token>`. A company user's token cannot reach any `/admin` route.
- **Who gets in:** the person must be an active admin whose role in the database is SUPERADMIN or SUPPORT **and** have inbox access (a grant). The token alone is not enough, because admin tokens currently carry SUPERADMIN for everyone. Someone without access gets `403`.
- **Envelope:** every JSON reply is `{ "success": boolean, "message": string, "data": ..., "timestamp": ISO-8601 }`. For a success the useful part is `data` (it is `null` for actions such as reply or resolve; `message` then says "Reply sent" and so on). For a failure `success` is `false` and `message` is a sentence you can show to the person.
- **Errors carry no code.** The server logs an error code, but the reply only has the HTTP status and `message`. So build the screen on the status code and show `message` as it is. Statuses used: `400` (bad input, with a message saying what), `401` (not signed in), `403` (no inbox access, or no file permission), `404` (ticket not found, or not one the inbox may see).
- **Dates** are ISO-8601 instants in UTC (`2026-12-02T11:30:00Z`). Show them in South African time.

## 2. What the inbox can and cannot see

Only tickets on the INTERNAL channel that are not deleted and **not confidential**. A company's internal notes are never returned. Files are listed by name only; their content needs a separate call with a written reason. If a ticket id is outside that set the server answers `404`, exactly as if it did not exist.

## 3. Calls

### List and search: `GET /tickets`

| Query parameter | Meaning |
|---|---|
| `tenant` | Company: its slug, its name, or its id. If a name matches more than one company the server answers `400` "use the company's slug" |
| `status` | A ticket status (`OPEN`, `IN_PROGRESS`, `WAITING_ON_CUSTOMER`, `WAITING_ON_THIRD_PARTY`, `RESOLVED`, `CLOSED`) |
| `priority` | `LOW`, `NORMAL`, `HIGH`, `URGENT` |
| `minAgeDays` | Only tickets at least this many days old |
| `q` | Text search |
| `assigned` | `me`, `unassigned`, or an admin's id |
| `escalated` | `true` or `false` |
| `page`, `size` | Zero-based page; size 1 to 100, default 25 |

Returns `data = { items: [...], total, page, size }`. Each item:

```json
{
  "ticket": { "id": "uuid", "tenantId": "uuid", "ticketNumber": "HD-2026-000123", "subject": "...", "priority": "HIGH",
              "status": "OPEN", "slaBreached": false, "requesterName": "...", "createdAt": "...", "updatedAt": "...", "dueAt": "..." },
  "tenantName": "Acme Pty Ltd", "tenantSlug": "acme",
  "assignedAdminId": "uuid or null", "assignedAdminName": "or null",
  "escalation": "TIER2 | ENGINEERING | null"
}
```

Known limit: the `assigned=unassigned` and `escalated` filters work on up to 2,000 tickets at a time; beyond that the result can be incomplete. Show a hint if `total` is large while those filters are on.

### One ticket: `GET /tickets/{id}`

`data`:

```json
{
  "ticket": {
    "summary": { "...same fields as an item's ticket above..." },
    "description": "...", "requesterEmail": "...", "firstResponseAt": "or null", "resolvedAt": "or null",
    "comments": [ { "id": "uuid", "authorName": "...", "authorType": "CUSTOMER | TEAM | SYSTEM", "body": "...", "createdAt": "..." } ],
    "files": [ { "id": "uuid", "name": "...", "type": "mime", "size": 12345, "scanStatus": "...", "createdAt": "..." } ]
  },
  "tenant": { "id": "uuid", "name": "...", "slug": "...", "email": "...", "status": "...", "usageTier": "or null", "activeModules": ["..."] },
  "platform": { "assignedAdminId": "or null", "assignedAdminName": "or null", "assignedAt": "or null", "escalation": "or null",
                "escalatedAt": "or null", "escalatedByName": "or null", "escalationReason": "or null" },
  "notes": [ { "id": "uuid", "authorName": "...", "body": "...", "createdAt": "..." } ]
}
```

`comments` is the conversation the company sees. `notes` and `platform` are HandyFlow's own and the company never sees them: show them in a clearly separate "Internal to HandyFlow" area so nobody mixes them up with the thread.

### Actions (each `POST`, JSON body, `data` is `null`)

| Call | Body | Rules |
|---|---|---|
| `/tickets/{id}/reply` | `{ "message": "..." }` | 1 to 10,000 characters. Appears in the company's thread as "HandyFlow Support (your name)". Refused with `400` if the ticket is resolved or closed |
| `/tickets/{id}/resolve` | none | Resolves and tells the company in the thread. `400` if already resolved or closed |
| `/tickets/{id}/assign` | `{ "assignToAdminId": "uuid" }` | Pick from `GET /staff`. Only people with inbox access can be assigned (`400` otherwise). Not visible to the company |
| `/tickets/{id}/escalate` | `{ "level": "TIER2" \| "ENGINEERING", "reason": "..." }` | Reason of 10 to 1,000 characters is required |
| `/tickets/{id}/notes` | `{ "note": "..." }` | 1 to 10,000 characters. Never shown to the company |
| `/tickets/{id}/attachments/{attachmentId}/download` | `{ "reason": "..." }` | Needs the separate file permission (`403` without it) and a reason of at least 10 characters. Returns the file bytes (`application/octet-stream`, `Content-Disposition: attachment`), **not** the JSON envelope. Leaves a visible line in the company's thread saying HandyFlow support opened the file |

Because the download is a `POST` that returns binary, fetch it as a blob and save it; do not navigate to it or put it in an `<a href>`. On a failure the body is JSON, so check the status before treating the body as a file. Do not preview files in the page; offer a download.

### Other reads

- `GET /tickets/{id}/access-log` returns `data = [ { id, adminEmail, action, reason, detail, at } ]`: everything platform staff did with this ticket, newest events included. Good for a "History" tab.
- `GET /staff` returns `data = [ { id, email, fullName, role, canViewAttachments } ]`: who can be assigned. Use `canViewAttachments` of the **signed-in** person (find them in this list by email) to decide whether to show the file download button.

### Managing access (SUPERADMIN only; others get `403`)

- `GET /grants` returns `data = [ { adminUserId, email, fullName, role, canViewAttachments, grantedAt, revokedAt } ]`.
- `PUT /grants/{adminUserId}` with `{ "canViewAttachments": true | false }` gives or changes access (body optional; empty means no file access).
- `DELETE /grants/{adminUserId}` removes access. You cannot remove your own (`400`).
- Only active SUPERADMIN or SUPPORT staff can be given access (`400` otherwise).

## 4. What the screen should show

1. **List page:** filters above a table (company, status, priority, age, assigned to me / unassigned, escalated, text). Columns: ticket number, company, subject, priority, status, SLA breached, assigned to, escalation, age. Pagination from `total`. Open a row to see the ticket.
2. **Ticket page:** header with the company (name, slug, tier, status, contact email, active modules), then the conversation, then a reply box. A side panel "Internal to HandyFlow" with assignee, escalation and the notes, and buttons for assign, escalate, resolve. A "Files" list with a download button for those allowed. A "History" tab from the access log.
3. **Access page** for superadmins only: the grants table with toggles for file access and a remove button.
4. **Wording the person needs to see:**
   - Before sending a reply: "This appears in the company's ticket as HandyFlow Support."
   - Before opening a file: "Opening this file is logged and the company will see that HandyFlow support opened it."
   - Everything staff do is recorded, including looking at a list; say so once on the page.

## 5. Things this contract does not cover

- The company's confidential tickets, and any other Desk data, are never reachable here by design.
- Platform replies do not send an email to the requester yet; they appear in the thread, and the company's own notifications decide whether anyone is told.
- Whether platform staff should see every non-confidential INTERNAL ticket, or only ones the company chooses to send to HandyFlow, is still your decision (section 24, item 1). If that changes, only the data returned changes; the calls above stay the same.
