# Lists in pages, and record pickers

## One page of a list

Each of the 40 largest lists has a second address: the old one with `/page` behind it. It asks for the same right and the same module, and hides the same records
(own team, own sites, own projects, own clients, confidential contracts). The old address still answers as before, until its screen has moved.

```
GET /api/v1/hr/overtime/page?status=PENDING&q=nkosi&sort=-workDate&size=50&total=true
→ data: { items: [...], nextCursor: "LXdvcm…" or null, total: 812 or null }
GET …&cursor=LXdvcm…        the next page: same filters, same sort
```

| | |
|---|---|
| `size` | 50 when left out, 200 at most |
| `sort` | one of the names below; a minus in front is highest or newest first. Left out: the first name, in the order of the old list |
| `cursor` | the `nextCursor` of the page before. Null means that was the last one |
| `total` | `true` also counts everything. It costs a second query, so ask for it once |
| `q` | words in the name, number or reference |
| 422 `VALIDATION_FAILED` | an unknown sort, a cursor of another order, or a cursor that was changed |

A page starts after the last record that was shown, not at a number. So page 100 is as quick as page 1, and a record that is added meanwhile moves nothing.

| # | List | Sort names (first is the usual one, ↓ newest or highest first) |
|---:|---|---|
| 1 | `clinic/billing/claims` | had one already: `?page=&size=&status=`, numbered pages; the Claims screen uses it |
| 2 | `training-provider/learner-documents` | documentNo ↓, issuedOn |
| 3 | `training-provider/assessment-attempts` | attemptNo ↓, assessedOn |
| 4 | `hr/overtime` | workDate ↓, createdAt |
| 5 | `supply-chain/inventory` | createdAt ↓, qtyOnHand |
| 6 | `collections-agency/clients/{id}/trust-transactions` | transactionDate ↓ |
| 7 | `projects/{id}/time-entries` | entryDate ↓, createdAt |
| 8 | `clinic/lab/results` | receivedAt ↓ |
| 9 | `security/shifts/range` | startAt |
| 10 | `warehousing/locations` | code |
| 11 | `collections-agency/clients/{id}/debtor-accounts/all` | placedDate ↓, debtorName, currentBalance |
| 12 | `crm/scoring/scores` | createdAt ↓, name (not the score: it is worked out per lead) |
| 13 | `training-provider/learner-enrolments` | createdAt ↓, startDate |
| 14 | `training-provider/applications` | createdAt ↓ |
| 15 | `training-provider/completions` | completionNo ↓, outcomeOn |
| 16 | `training-provider/learners` | surname, createdAt |
| 17 | `training-provider/enrolment-funding` | fundedFrom ↓ |
| 18 | `warehousing/clients/{id}/items/all` | sku, description |
| 19 | `warehousing/stock-alerts/thresholds` | warehouse, sku |
| 20 | `accounting/fixed-assets` | assetNumber, name, acquiredOn |
| 21 | `insurance-brokerage/clients/all` | clientName, createdAt |
| 22 | `hr/attendance/register` | lastName, employeeNumber |
| 23 | `identity/users` | lastName, email, createdAt. No permissions in this list |
| 24 | `workers` | lastName, staffNo, createdAt |
| 25 | `identity/invitations` | createdAt ↓, email |
| 26 | `hr/tax-certificates/issued` | surname |
| 27 | `supply-chain/inventory/low-stock` | createdAt ↓, qtyOnHand |
| 28 | `training-provider/learnership-agreements` | agreementNo ↓ |
| 29 | `training-provider/workplace-placements` | placementNo ↓ |
| 30 | `property/maintenance` | urgency (open and urgent first), createdAt |
| 31 | `fuel/invoicing/queue` | deliveredAt |
| 32 | `fuel/purchase-orders` | createdAt ↓, poNumber |
| 33 | `projects/{id}/documents` | type, createdAt, title |
| 34 | `projects/time-approvals` | entryDate |
| 35 | `earthmoving/hire-charges` | createdAt ↓, amount |
| 36 | `contracts/obligations` | dueDate |
| 37 | `hr/pay-adjustments` | createdAt ↓ |
| 38 | `security/checkpoints` | site, name |
| 39 | `clinic/billing/payments` | recordedAt ↓, amount |
| 40 | `clinic/appointments/range` | scheduledAt |

The order of the table is by estimated size in a company with 5,000 staff, 300 branches and three years of data.

In code: `ListQuery` says which rows, `ListPages` reads one page, `ListRequest` holds the parameters. Conditions and sort expressions are written in the code; what comes from a request goes in as a value.
A new list needs an index on `(tenant_id, <usual order>, id)` once a company can have some tens of thousands of rows. `PagedListsTest` fails when a page asks for another right or module than its list.

## Choosing a record

```
GET /api/v1/lookups/{kind}?q=nko&size=20
GET /api/v1/lookups/{kind}?ids=<uuid>,<uuid>
→ data: { items: [{ id, label, hint, status }], nextCursor }
```

| Kind | Right | Module | Can be chosen |
|---|---|---|---|
| `customers` | `CUSTOMER_READ` | crm | status ACTIVE |
| `suppliers` | `SCM_READ` | supply_chain | status ACTIVE (approved) |
| `employees` | as the list of employees; a team manager finds only the team | hr | not terminated |
| `products` | as `GET /catalogue/items`: also invoicing and the till | catalogue | status ACTIVE |
| `vehicles` | `FLEET_READ` | fleet | not retired |
| `accounts` | `ACCOUNTING_READ` | accounting | active |
| `patients` | `CLINIC_PATIENT_READ` | clinic | not archived or merged |

`q` looks among the records that can be chosen, 20 at a time and at most 50. A `nextCursor` means there are more: ask for another letter. `ids` (at most 200) fills in what a form already holds; a customer who has been
blocked since then still comes back with the name and the status. A deleted record, one of another company and one outside the person's scope are left out without saying why.
The hint never holds an identity number, bank details, pay or anything medical.

A module is refused exactly as on its own screens: fleet and clinic always, the others when the owner switches enforcement on for them. The addresses are in `ModuleEntitlementPaths`.

A new kind is one class that implements `shared.LookupProvider` in the module that owns the record, one line in `ModuleEntitlementPaths`, and one line in the table above.
