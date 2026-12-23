# Insurance Brokerage: policy documents and the private client link

Security properties are in `IB_03` sections 4 and 5; this document is about how the features work and how staff use them.

## 1. Policy documents (`InsBrokPolicyDocumentService`, V1475)

| Item | Detail |
| --- | --- |
| Where | "Documents" panel on a policy (Policies screen) |
| Types | `SCHEDULE`, `CERTIFICATE`, `INVOICE`, `ENDORSEMENT`, `VALUATION`, `OTHER` |
| Size | At most 15 MB; the type is checked from the file's content, not its name |
| Names | Cleaned to a safe name; a file name with 13 digits in a row is refused |
| Who | READ lists and downloads; MANAGE uploads, shares, un-shares, deletes; limited to policies of clients the person may see |
| Sharing | **Private until staff tick "share with client"** (off by default). Shared files appear on the client page; un-share to hide again |
| History | Upload, share, un-share and delete are recorded by **document type only**, never the file name |
| Delivery | Sent as an attachment with `nosniff` and `no-store` |

## 2. The private client link (`InsBrokClientLinkService`, `InsBrokClientPortalService`, V1474, V1476)

### Staff
1. Open the client (Clients screen) and use the **Client link** panel (MANAGE or ADMIN).
2. **Make a link**: give it a label, choose a life of **7, 30 or 90 days**, and tick **Show fees** only if the client should see their fees on this link (per link, off by default).
3. The full address is **shown once**. Copy it and send it to the client yourself; HandyFlow does not send it and cannot show it again (only a hash is stored).
4. The panel lists links with status `ACTIVE`, `EXPIRED` or `REVOKED`, last used time and use count, and a **Fees shown** tag.
5. **Switch off** (revoke) a link at any time; it stops working immediately.

### The client
Opens `/brokerage-client/<secret>` with no sign-in and sees, read-only:
- their policies (number, insurer, cover, dates, status, premium),
- their commission invoices with the balance (a negative balance is shown as zero),
- files staff have shared,
- **fees** (type, amount, date, reference, status, paid date) only when the link was made with Show fees.

### What the client never sees
Commission rates, adviser, notes, cancel reasons, contact details, ID numbers, ledger detail, splits, storage keys, uploader names, **fee notes and waive reasons**. A fee reference that looks like an ID number is dropped.

### Behaviour worth knowing
- **Every call re-checks the link**, including file downloads. An expired, revoked, wrong or inactive-client link all answer "not found" and look identical.
- Calls are **rate limited**; responses are `no-store`; the page makes GET requests only.
- Revoking or expiry cannot be undone: make a new link.
- The link is for one client only and shows nothing about any other client.

## 3. Policy splits on screen (V1473, V1477)

On a bound policy the "Adviser split" panel lists who shares it today and the **versions by start date**. Admins get *Change*: add 2 to 5 advisers, "Share evenly", a running total that must be 100, and a **"Starts from"** date (default today). A past date shows a note that it changes how earlier income is credited from that date and records the change. Remove a version by its date (admin).

## 4. History buttons

Managers see a **History** button on clients, insurers and policies; it shows the entries described in `IB_03` section 2.

## 5. CSV downloads

The adviser statement CSV is named by month only, never by adviser, and any cell that starts with `=`, `+`, `-` or `@` is neutralised so a spreadsheet does not run it as a formula.
