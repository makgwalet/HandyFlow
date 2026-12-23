# Insurance Brokerage: access model

Every endpoint's right is in `reference/IB_API_REFERENCE.md` (160 endpoints, generated).

## Permissions

| Permission | Meaning |
| --- | --- |
| `INSURANCEBROKERAGE_READ` | View clients, policies and the records around them |
| `INSURANCEBROKERAGE_MANAGE` | Create and change records, run the policy lifecycle, record payments and credit notes, work statements |
| `INSURANCEBROKERAGE_ADMIN` | Full administration: settings, agreements, advisers, branches, onboarding decisions and verification, splits, tools that cover every client |
| `INSURANCEBROKERAGE_VIEW_ALL` | See every client while adviser or branch access is on (V1391). **No role holds it until an owner grants it**; a role needs a fresh sign-in after it is granted |

The module also needs the module switch (module key `insurancebrokerage`). Section visibility on the web follows `anyPermission` in `INSURANCE_BROKERAGE_SECTIONS` (the Income section needs ADMIN or VIEW_ALL).

## Rights by area

| Area | Read | Change | Admin only |
| --- | --- | --- | --- |
| Clients, insurers, products | READ | MANAGE | Set a client's adviser; branches; stages/segments/onboarding setup |
| Policies | READ | MANAGE (bind, activate, lapse, reinstate, cancel, renew) | **Splits** (set, remove) |
| Commission invoices, payments, credit notes | READ | MANAGE | |
| Agreements | READ | | Add, end |
| Expected commission, clawbacks | READ | MANAGE | |
| Insurer statements | READ | MANAGE | When adviser or branch access is on, statements are **admin or see-all only** |
| Fees, claims, complaints, endorsements, quotes, advice, leads | READ | MANAGE | |
| Onboarding checklist | READ | MANAGE (request, receive, waive) | Verify, take back verification, decide (approve/reject/hold/reopen), item setup |
| Representatives, training | READ | MANAGE | Governance settings (window, hours figure) |
| History | | MANAGE | |
| Income report | | | ADMIN or VIEW_ALL only |
| Adviser statement | READ (own); anyone who sees every client may open anyone's | | |
| Settings (VAT, client invoice on activation, adviser access, credit on cancel) | READ | | Change (PUT) |
| Client links | | MANAGE | |
| Policy documents | READ (list/download) | MANAGE (upload, share, delete) | |

## Adviser access and branch access (`InsBrokAccessService`)

Both **off by default**; admins turn them on in the settings card and on the Clients screen.

| Switch | Effect when on |
| --- | --- |
| Adviser access (V1379) | Non-admins see only clients where they are the adviser, plus those clients' policies, invoices, expected commission, clawbacks, claims, endorsements, complaints, fees, quotes, renewals, advice and the invoices-to-review list. A client you add is given to you; clients with no adviser are seen by admins only |
| Branch access (V1391) | Non-admins who do not hold VIEW_ALL see only clients in their own branch (one branch per client and per person); a person with no branch sees none |
| Both | Both limits apply: your own clients within your branch |
| Admin / VIEW_ALL | See everything under either switch |

Not limited by these switches: the **change history** (already manage/admin), insurer and agreement settings, **leads** (they stay with the person who owns them; branch does not apply), representatives and training (not tied to clients). Insurer statements become admin-only because a statement covers every client.

A record out of reach answers **"not found"**, never "forbidden".

## Segregation of duties

| Action | Rule |
| --- | --- |
| Verifying onboarding evidence, deciding onboarding | Admin only; a decision is only ever added |
| Changing a split or a client's adviser | Admin only; recorded without names |
| Changing a commission rate with an insurer | An agreement is never edited: admin ends and adds a new one |
| Issuing a credit note | Manage or admin; cannot exceed what is owing; a reason of 5+ characters |
| Cancelling a policy | Manage or admin; with "credit on cancel" the same rights as a manual credit note |
| Opening the Income report | Admin or see-all only |

## The public surface

Only the two client-link calls under `/api/public/brokerage-client/{token}` (the page overview, and a shared document) are unauthenticated. They are rate limited, `no-store` and re-check the link on every call. See `IB_03`.

## Starting roles

The module has no role templates. Grant READ, MANAGE or ADMIN to roles in Settings > Roles, and VIEW_ALL deliberately.
