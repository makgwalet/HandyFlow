# CRM: integrations guide

How other systems send leads in, receive changes out, and move customers by file. For people who connect a website form, an automation tool or their own software. Everything here was read from the code; none of it was run against a live server in this work, so test each connection once with the buttons in the Integrations screen.

You need the `CRM_INTEGRATIONS` permission to create keys and webhooks.

## Lead capture

A public address that accepts a lead from a website form or another system. No sign-in; a **capture key** names the account.

### Make a key

**Customers, then Integrations, then Capture keys, then New key.** Give it a name (up to 120 characters) and, if you wish, a default lead source. The full key is shown **once**. It looks like `hf_crm_` followed by 43 characters. Only a fingerprint is stored, so a lost key cannot be recovered; make a new one and revoke the old. An account may have 10 live keys at most, so use one per form or system and name them so you know which to revoke.

### Send a lead

```
POST  https://<your HandyFlow address>/api/v1/public/crm/leads
X-Crm-Key: hf_crm_...
Content-Type: application/json

{
  "name": "Thandi Mokoena",
  "company": "Mokoena Plumbing",
  "email": "thandi@example.co.za",
  "phone": "+27 82 555 0100",
  "message": "Please quote for 12 geysers.",
  "source": "WEBSITE",
  "consent": true,
  "utmSource": "google", "utmMedium": "cpc", "utmCampaign": "geysers-nov",
  "pageUrl": "https://example.co.za/quote",
  "fields": { "region": "Gauteng" },
  "website": ""
}
```

| Field | Rule |
|---|---|
| `name` or `company` | At least one. If both are sent, the **company** becomes the lead's name and the person is written in its notes |
| `email` | Optional; must look like an email; kept in lower case |
| `phone` | Optional; must start with `+` or `0` and have 7 to 20 digits, spaces or hyphens |
| `message` | Up to 2,000 characters, kept in the lead's notes |
| `source` | A lead source (`WEBSITE`, `REFERRAL`, `WALK_IN`, `PHONE`, `EMAIL`, `SOCIAL_MEDIA`, `ADVERT`, `EVENT`, `PARTNER`, `OTHER`). Spaces and hyphens are tolerated. Anything else uses the key's default, then `WEBSITE` |
| `consent` | **Only an explicit `true` counts.** Missing or false is no consent. Needs an email. Recorded as marketing consent from a web form |
| `utmSource`, `utmMedium`, `utmCampaign` | Up to 100 characters each, kept in notes |
| `pageUrl` | Kept only if it is a plain `http(s)` address, up to 300 characters |
| `fields` | Values for the account's custom fields, by field key. A custom field marked required must be present |
| `website` | **A robot trap.** Leave it empty. A lead with this filled in is quietly ignored |

### What comes back

```json
{ "success": true, "data": { "status": "CREATED" } }
```

| Status | Meaning |
|---|---|
| `CREATED` | A new lead was made, then routed, scored and sent to workflows and webhooks |
| `ATTACHED` | The email already belongs to a customer; the enquiry was added to that record's timeline and no second record was made |
| `DUPLICATE` | The same new email arrived twice at once; one was kept |
| `IGNORED` | The robot trap was filled in |

Errors: `400` with a readable message for a bad field; `401` "A valid API key is required" for a missing, wrong or revoked key; `403` "CRM is not active for this account"; `429` when more than **60 requests in 60 seconds** come from one IP address.

**Behind a shared proxy** every visitor appears to come from one address and shares that limit. Send from your own server, not from visitors' browsers, if you expect bursts.

**Do not put the key in a web page's code.** Anyone can read it. Send the form to your own server, which adds the key. (A key in a page can still be revoked, and it can only create leads, not read anything.)

## Webhooks

A webhook tells another system when something changes: a lead arrives, a stage moves, a deal is won.

### Set one up

**Customers, then Integrations, then Webhooks, then New webhook.** Give a name, an **https** address, and tick the events. The signing secret is shown **once**. Up to 10 webhooks per account. Press **Test** to send a `PING`; a test does not count towards suspension.

### Events

| Event | When | What `data` carries |
|---|---|---|
| `LEAD_CREATED` | A new **lead** (not a customer) is made by hand or through capture; not by import | The customer |
| `STAGE_CHANGED` | A lead moves stage | The customer |
| `LEAD_CONVERTED` | A lead becomes a customer | The customer |
| `CUSTOMER_UPDATED` | A customer is edited | The customer |
| `CUSTOMER_DELETED` | A customer is deleted | The customer |
| `OPPORTUNITY_CREATED` | A deal is made | The opportunity |
| `OPPORTUNITY_WON` | A deal is won | **The customer**, not the opportunity |
| `OPPORTUNITY_LOST` | A deal is lost | The opportunity |
| `PING` | The Test button only | `{ "message": "This is a test from HandyFlow." }` |

The `OPPORTUNITY_WON` shape is an inconsistency (see [12](12-DECISIONS-AND-OPEN-ITEMS.md)); do not assume it matches the other two.

### What a message looks like

```
POST <your address>
Content-Type: application/json
User-Agent: HandyFlow-Webhooks/1
X-HandyFlow-Event: LEAD_CREATED
X-HandyFlow-Delivery: 3f6c2d3e-....-....
X-HandyFlow-Timestamp: 1767225600
X-HandyFlow-Signature: sha256=<hex>
X-HandyFlow-Signature-V2: sha256=<hex>

{ "event": "LEAD_CREATED", "occurredAt": "2026-12-03T08:15:30Z", "data": { ... } }
```

**The customer** in `data`: `id`, `name`, `email`, `phone`, `type`, `stage`, `source`, `dealValue`, `ownerId`.

**The opportunity** in `data`: `id`, `name`, `customerId`, `customerName`, `stage`, `amount`, `expectedCloseDate`, `ownerId`, `lostReason`.

`X-HandyFlow-Delivery` is the **message's id**. It is the same on every retry and every resend, so use it to ignore a message you already handled.

### Verifying a message

Always verify before trusting a message. Prefer **V2**, which includes the time so a captured message cannot be replayed later.

- **V2:** HMAC-SHA256, keyed with your secret, over `timestamp + "." + body`, written as `sha256=` and lower-case hex. The timestamp is the `X-HandyFlow-Timestamp` header, in seconds. Refuse a message more than about five minutes old.
- **V1** (older): the same HMAC over the body alone, in `X-HandyFlow-Signature`. It has no time, so it cannot stop a replay.

Use the **raw request body bytes**, before any JSON parsing, and a constant-time comparison.

```python
import hmac, hashlib, time

def verify(secret: bytes, headers, raw_body: bytes) -> bool:
    ts = headers["X-HandyFlow-Timestamp"]
    if abs(time.time() - int(ts)) > 300:
        return False
    expected = "sha256=" + hmac.new(secret, ts.encode() + b"." + raw_body, hashlib.sha256).hexdigest()
    return hmac.compare_digest(expected, headers["X-HandyFlow-Signature-V2"])
```

This example was checked for self-consistency (a correct message passes, an old one fails); it was not run against a real HandyFlow message.

### Delivery and retries

- Answer with any `2xx` within **5 seconds**. Do the real work afterwards.
- A message is tried **3 times in all**: after 30 seconds, then after 5 minutes. Only a busy, slow or down receiver is retried (`408`, `425`, `429`, any `5xx`, a timeout, or no connection). A refusal such as `401` or `404`, a redirect or a blocked address is not retried.
- A message that fails all attempts is marked `DEAD` and kept for 30 days. **Resend** it from the failed-messages list once the receiver is fixed.
- **Ten failures in a row suspend the webhook.** Save it again to clear the suspension. While it is off, new messages wait; after 30 days they are given up.
- Delivery is **at least once**. A retry after a slow success can send the same message twice.
- Rotating the secret makes the old one stop working at once; update the receiver first or at the same moment.

### What a webhook will refuse

Refused when you save it:

| Reason | Message |
|---|---|
| Not https | "The address must start with https://" |
| A name or password in the address | "The address cannot contain a user name or password" |
| `localhost`, `.local`, `.internal`, `.lan`, or a name with no dot | "That address points inside a private network" |
| A private, loopback, link-local, carrier-grade or multicast IP typed in | the same |
| No events chosen, or `PING` chosen | "Choose at least one event" |

Refused when sending (the name is looked up each time): an address that **resolves** to a private or link-local network is never called, so pointing a public name at an internal machine does not work. **Redirects are never followed**; give the final address. These protections cannot be turned off.

## Import and export files

### Import

**Customers, then Import.** One `.csv` or `.xlsx` file, up to **5 MB** and **2,000 rows**. The first row must be a header with a `name` column. Header names are matched without regard to case.

| Column | Meaning |
|---|---|
| `name` | Required, up to 255 characters |
| `email` | Optional; must be valid. A row whose email already exists is skipped ("Duplicate email") |
| `phone` | Optional; must start with `+` or `0`, 7 to 20 digits, spaces or hyphens. An existing phone is skipped ("Duplicate phone") |
| `taxnumber` | VAT or tax number |
| `notes` | Up to the notes limit |
| `tags` | Tags for the customer |
| `customertype` | Whether the row is a company or a person |
| `leadsource` | `walk in`, `Walk-In` and `WALK_IN` all work; blank or unknown is left empty |

Each row is checked on its own; good rows are created and bad rows are listed with the row number as a person sees it in the spreadsheet (the header is row 1). A row whose name is very close to an existing customer (similarity above 92%) is skipped as a "Potential duplicate".

**What import does not do:** it does not route leads, run workflows, queue webhooks, send notifications, write audit lines or record consent. The importer becomes the owner. If your process depends on any of those, do it afterwards by hand or tell the module owner (see O4 and O6a in [12](12-DECISIONS-AND-OPEN-ITEMS.md)).

### Export

**Customers, then Export** gives a CSV of active customers with the columns: ID, Name, Type, Status, Email, Phone, VAT Number, Street, Suburb, City, Province, Postal Code, Tags, Notes, Created, Updated. It starts with a byte-order mark so Excel opens accents correctly. Up to 50,000 rows, needs `CUSTOMER_EXPORT`, and is written to the audit log. Opportunities and segments have their own exports.

The audit log itself exports to CSV, up to 20,000 lines, with `CRM_AUDIT_READ`.

## Checklist for a new integration

1. Make a key or webhook named after the system, not the person.
2. Test with the **Test** button (webhooks) or one lead with a throw-away email (capture).
3. Verify signatures. Treat `X-HandyFlow-Delivery` as an idempotency key.
4. Note who owns the receiver. When they leave, revoke or re-point it.
5. Review the list each quarter ([09](09-COMPLIANCE-AND-DATA-PROTECTION.md#suggested-routine-for-the-person-responsible)).
