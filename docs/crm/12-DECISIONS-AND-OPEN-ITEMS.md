# CRM: decisions and open items

Two lists. **Decisions** are behaviours the code has chosen, written down so nobody has to rediscover them. **Open items** are gaps or oddities found while documenting; none was changed by this work, and each is for the owner of the module to decide. Each item says what it is, where it shows, and what a fix would touch. They are ranked by how likely they are to hurt someone, not by effort.

## Decisions the code has made

| # | Decision | Why it matters |
|---|---|---|
| D1 | A webhook message is written in the **same transaction** as the change, then sent later by a worker | Nothing is lost on a crash; nothing is sent for a rolled-back change. Receivers see each message at least once, so they must de-duplicate |
| D2 | Workflows and webhook wake-ups run **after commit**, in their own transaction | A failing workflow can never undo a customer change; it can also silently not run (logged) |
| D3 | Webhook sends refuse private addresses and never follow redirects | Stops a webhook being aimed at the platform's own network. Cannot be switched off |
| D4 | Ten failures in a row suspend a webhook | Stops a dead receiver being hammered. Saving the webhook clears it |
| D5 | Erasure keeps the **consent rows** | Lets the account prove consent existed. Contacts, activities and opportunities are anonymised, not deleted, so history counts stay |
| D6 | Erasure is blocked by active bookings, branches or unpaid invoices | Financial records must stay whole |
| D7 | Merge is refused if any non-CRM table still points at the customer being removed | Prevents orphaned invoices and bookings. The cost: such customers cannot be merged until the other module is dealt with |
| D8 | Lead scoring is clamped to 0–100; Hot is 60 and above, Warm 30 and above | Fixed in code, not a setting |
| D9 | Routing is first matching rule, then round-robin among up to 20 people, under a row lock | Two simultaneous leads cannot get the same turn |
| D10 | Search with the extension missing still works | `pg_trgm` indexes are an optimisation, skipped if not allowed |
| D11 | Lead-capture answers `ATTACHED` when the email already belongs to a customer | The enquiry is kept on the existing record rather than creating a second one |
| D15 | A lead that looks like an existing customer converts only with a written reason (0968) | Never a second client by accident; the reason is audited. Matching is by VAT number, phone and name; no database constraint |
| D12 | Default consent retention is 7 years | Per-record override possible |
| D13 | The module guard refuses CRM calls for an account without the CRM, except the public capture endpoint, which checks inside | One place to look, one exception |
| D14 | Permissions are not tied to ownership | See open item O1 |

## Open items

### High

**O1. No "own records only" access.** Anyone with `CUSTOMER_READ` sees every customer and lead of the account. The "mine" filter shows records owned by the person **or by nobody**, and is only a filter. For a business where sales staff should not see each other's customers, the module cannot do it. A fix touches every repository query and the permission model.

**O2. `CUSTOMER_UPDATE` is too broad.** After the V1018 split it still covers segments, campaigns, deleting an opportunity and scheduled reports, as well as editing a customer. Someone who may fix a phone number may also email a campaign to a segment. A fix is a further split plus a migration that grants the new permissions where `CUSTOMER_UPDATE` is held.

**O3. Erase and merge need no second person.** One user with `POPIA_ERASE` can erase irreversibly; one with `CUSTOMER_MERGE` can merge. Eight of the twelve permissions are marked sensitive, but marking does not require approval. Whether erasure should need a second approver is a policy decision.

**O4. Imported records skip everything that follows a change.** Import creates customers directly with the importer as owner. It does not route leads, fire workflows or webhooks, send notifications, or write audit lines. A business that depends on routing or on a webhook for every new customer will miss the imported ones. A fix routes the import through the same path as a manual create, at some cost in speed.

**O5. No automatic action after the retention date.** The nightly job flags and emails; nothing purges. If nobody acts, personal data is kept past its stated period.

### Medium

**O6a. Imported people have no consent record.** The customer import file carries no consent columns, so a person imported from a list has no record of how or whether they agreed to be contacted. Only a hand-entered record, a ticked web-form box or Marketing's opt-in creates one.

**O6. Follow-ups with no assignee are never mailed.** The reminder job marks them as reminded (so they are not tried again) but emails nobody. The person who should have been reminded is never told. Fix: send to the customer's owner, or to the account admins, or leave them un-marked.

**O7. The inactivity sweep includes leads.** There is no type filter, so a lead nobody has touched for the period is marked inactive, which may be wanted, may not.

**O8. `OPPORTUNITY_WON` has a different payload from created and lost.** Won carries customer data; created and lost carry the opportunity. A receiver has to branch on the event. Changing it breaks existing receivers, so it needs a versioned payload.

**O9. Audit writes can fail without anyone knowing.** A failure to write an audit line is logged and swallowed so the action still succeeds. The audit log is therefore not proof that something did not happen.

**O10. `app.frontend.url` defaults to localhost.** Left unset in production, every CRM email's button points at `http://localhost:5173`. A check at start-up that refuses the default in a production profile would close it.

### Low

**O11. Saved views live in the browser** (local storage, per user). They are lost with the browser and not shared. A fix is a small table and two endpoints.

**O12. `CustomerCommunication` is in `application/internal`** rather than `domain/model`.

**O13. `crmApi.ts` borrows helpers from Fleet** (`../fleet/apiShape`). A shared home would remove the cross-feature import.

**O14. A few services use `@Autowired(required=false)` fields.** A missing bean becomes a quiet no-op.

**O15. A stale comment in `CustomerInactivityScheduler`** describes behaviour the code no longer has; V195 to V197 carry a stale "rename this file" first line. Comments only.

**O16. No test walks every endpoint's permission.** The documentation is generated from the annotations, which is accurate to the code, but nothing checks the annotations are right.

## Questions only the owner can answer

1. Should sales staff see only their own customers (O1)?
2. Should erasure and merge need a second approver (O3)?
3. After the retention date, should the system purge, or only remind (O5)?
4. Should imported customers go through routing and workflows (O4)?
5. Who should be reminded of a follow-up that has no assignee (O6)?
6. Is it intended that leads are included in the inactivity sweep (O7)?

## Not verified in this work

- The SQL files were run against a stand-in schema only.
- No screen was looked at; the user guide marks where it is unsure.
- Spring wiring, Hibernate mapping and the full test suite were not run (the sandbox cannot start them).
- Counts (130 endpoints, 12 permissions, 27 tables) come from the generator reading the source, and match the number of mapping annotations.
