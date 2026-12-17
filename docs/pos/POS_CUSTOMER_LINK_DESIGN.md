# POS customer link and purchase history — design

Status: design in 0700. **C1 and the C3 warning built in 0701** on the defaults CL-1..CL-4. C2 (history) built in 0702.

## Where things stand

- A POS sale has `customer_id` and `customer_name`, but the till screen only sends a **typed name**; it never sends a customer id. So no sale made from the screen today is linked to a CRM customer. An index on `customer_id` already exists.
- CRM already has a public facade (`CrmFacade`): look up a customer by id, by exact name, by email, and a customer summary (type, status including blocked). It has **no search-as-you-type**.
- POS is not yet allowed to depend on CRM (`pos/package-info.java` lists shared, catalogue, notifications, accounting, audittrail, supplychain).
- The existing facade comment says a name that matches more than one customer "must not be guessed". I keep that rule.

## What I propose (three small slices, each off by default or read-only)

| Slice | What | Change |
|---|---|---|
| C1 | **Pick a customer at the till.** A search box in the sell panel. Choosing a customer sends their id and name with the sale; typing a free name still works exactly as now (walk-in and named-but-unlinked sales are unchanged). | CRM: one new facade method `searchActiveCustomers(tenant, text, limit)` (name, email or phone prefix, at most 10). POS: allow `crm` as a dependency, route `GET /pos/customers/search?q=` (POS_SELL), screen change. No migration. |
| C2 | **Purchase history for a linked customer.** Their sales and refunds, newest first, with totals and what they bought, paged. | POS-owned data only: route `GET /pos/customers/{id}/purchases` and a small panel. No migration (uses the existing index; I would add a composite index on tenant, customer, created_at if the check on a real database shows it is needed). |
| C3 | **A blocked customer warning.** The picker shows a plain "This customer is blocked in CRM" notice. It is a warning, not a refusal, because whether a blocked customer may buy (and pay on account) is OD-10. | Read from the same summary. |

## Rules

- **Never guess a link.** Old sales with only a typed name stay unlinked. I will not match them by name to a customer, even when exactly one matches, because history would then be wrong whenever two people share a name. A manager-run "link these sales" tool is a possible later slice; I do not build it.
- **Walk-in stays the default.** No customer is required; nothing about speed at the till changes unless a customer is chosen.
- **POS keeps its own records.** POS shows its own transactions about the customer. It does not write onto the CRM timeline in this phase (the facade's log is for calls, emails and meetings, and a sale is not one of those); a "purchase" timeline entry is a CRM design question.
- **Personal information.** A purchase history is personal data. I make no legal claim about it. I propose C2 needs POS_READ (the same people who can already open the transaction list with the customer's name on it), and I record it so you can tighten it. Say if you want it manager-only.
- **No credit, no account sales, no loyalty.** Those are OD-10 and OD-11 and come after this.
- Customer ids always come from the tenant's own CRM (the lookup is tenant-scoped); a chosen id that CRM does not know is refused with a plain message.

## Out of scope

Customer creation from the till, merging duplicates, marketing consent, statements, credit limits, loyalty points, and any CRM screen change.

## Points for you (defaults apply if you say nothing)

- **CL-1:** C1 needs a new CRM facade method (a CRM-module change). Default: yes, as a small read-only method; the alternative is exact-name or exact-email lookup only, which is poor at a till.
- **CL-2:** C2 viewable with POS_READ (default) or manager-only.
- **CL-3:** C3 is a warning, not a block (default).
- **CL-4:** order C1, C3, C2 (default), since history is useful only once sales carry an id.

## Tests planned

CRM: a facade method test and a tenant-isolation test. POS: a service test that a chosen customer id is stored and an unknown id is refused, and that a typed name still works; the permission-table rows; front-end tests for the picker (debounce, pick, clear, blocked notice). The `ArchitectureVerificationTest` run on your side for the new module dependency.
