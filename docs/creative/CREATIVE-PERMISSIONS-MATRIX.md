# Creative: permissions matrix

Generated 2 December 2026 from the `@PreAuthorize` annotations on every Creative controller. "yes" means that permission alone opens the endpoint. A person needs **any one** of the marked permissions. `CREATIVE_MANAGE` is the older umbrella: it appears wherever PRODUCE or CLIENT does, so no role that held it lost access. A test (`CreativeAuthorityMatrixTest`) fails if a produce or client method does not also accept `CREATIVE_MANAGE`.

Every endpoint also calls `FeatureGuard.requireModule("creative")` (the company must have the module), and every row is limited to the caller's own company (tenant). ADMIN holds every permission.

## 1. Summary by permission

| Permission | Can |
|---|---|
| CREATIVE_READ | Read jobs, briefs, enquiries, proofs and files, deliverables, plan, revisions, scope changes, assets, templates, delivery packages, costing (hours only, unless also FINANCE), freelancer-free workload, certificate |
| CREATIVE_PRODUCE | Create, change, move and delete jobs; upload proofs and deliverables; plan, milestones, tasks; delivery packages; assets and versions; templates |
| CREATIVE_CLIENT | Create, change, lose and reopen enquiries; save a brief |
| CREATIVE_MANAGE | All of PRODUCE and CLIENT, plus quote and invoice from a job |
| CREATIVE_FINANCE | Overview, profitability report, retainers, default hourly rate, other costs, freelancers (all), quote and invoice from a job; sees money in the Costing tab |
| Shared (MANAGE, PRODUCE or CLIENT) | Convert an enquiry; set approvers and send a proof; team comments; scope changes; client page link; log, change and delete time |

Reading money: the Costing response hides rates, costs, quote, budget, margin and freelancer cost from anyone without CREATIVE_FINANCE (`moneyHidden: true`). The job response itself still carries budget and quoted amount for readers (known limit).

## 2. Endpoint by permission

| Method and path | READ | MANAGE | PRODUCE | CLIENT | FINANCE |
|---|---|---|---|---|---|
| `GET /api/v1/creative/assets` | yes |  |  |  |  |
| `GET /api/v1/creative/assets/{id}` | yes |  |  |  |  |
| `POST /api/v1/creative/assets` |  | yes | yes |  |  |
| `PUT /api/v1/creative/assets/{id}` |  | yes | yes |  |  |
| `POST /api/v1/creative/assets/{id}/versions` |  | yes | yes |  |  |
| `GET /api/v1/creative/assets/{id}/versions/{versionNumber}/file` | yes |  |  |  |  |
| `DELETE /api/v1/creative/assets/{id}` |  | yes | yes |  |  |
| `GET /api/v1/creative/capacity` | yes |  |  |  |  |
| `GET /api/v1/creative/summary` | yes |  |  |  |  |
| `GET /api/v1/creative/jobs` | yes |  |  |  |  |
| `GET /api/v1/creative/jobs/{id}` | yes |  |  |  |  |
| `POST /api/v1/creative/jobs` |  | yes | yes |  |  |
| `PUT /api/v1/creative/jobs/{id}` |  | yes | yes |  |  |
| `POST /api/v1/creative/jobs/{id}/action/{action}` |  | yes | yes |  |  |
| `DELETE /api/v1/creative/jobs/{id}` |  | yes | yes |  |  |
| `POST /api/v1/creative/jobs/{jobId}/quote` |  | yes |  |  | yes |
| `GET /api/v1/creative/jobs/{jobId}/quote` | yes |  |  |  |  |
| `POST /api/v1/creative/jobs/{jobId}/invoice` |  | yes |  |  | yes |
| `GET /api/v1/creative/jobs/{jobId}/proofs` | yes |  |  |  |  |
| `POST /api/v1/creative/jobs/{jobId}/proofs` |  | yes | yes |  |  |
| `GET /api/v1/creative/jobs/{jobId}/proofs/{proofId}/file` | yes |  |  |  |  |
| `GET /api/v1/creative/jobs/{jobId}/proofs/{proofId}/certificate` | yes |  |  |  |  |
| `POST /api/v1/creative/jobs/{jobId}/proofs/{proofId}/approvers` |  | yes | yes | yes |  |
| `POST /api/v1/creative/jobs/{jobId}/proofs/{proofId}/send` |  | yes | yes | yes |  |
| `POST /api/v1/creative/jobs/{jobId}/proofs/{proofId}/comments` |  | yes | yes | yes |  |
| `GET /api/v1/creative/jobs/{jobId}/deliverables` | yes |  |  |  |  |
| `GET /api/v1/creative/jobs/{jobId}/deliverables/{deliverableId}/file` | yes |  |  |  |  |
| `POST /api/v1/creative/jobs/{jobId}/deliverables` |  | yes | yes |  |  |
| `GET /api/v1/creative/jobs/{jobId}/costing` | yes |  |  |  |  |
| `PUT /api/v1/creative/jobs/{jobId}/costing/rate` |  |  |  |  | yes |
| `POST /api/v1/creative/jobs/{jobId}/costing/time` |  | yes | yes | yes |  |
| `PUT /api/v1/creative/jobs/{jobId}/costing/time/{id}` |  | yes | yes | yes |  |
| `DELETE /api/v1/creative/jobs/{jobId}/costing/time/{id}` |  | yes | yes | yes |  |
| `POST /api/v1/creative/jobs/{jobId}/costing/costs` |  |  |  |  | yes |
| `PUT /api/v1/creative/jobs/{jobId}/costing/costs/{id}` |  |  |  |  | yes |
| `DELETE /api/v1/creative/jobs/{jobId}/costing/costs/{id}` |  |  |  |  | yes |
| `GET /api/v1/creative/jobs/{jobId}/delivery-packages` | yes |  |  |  |  |
| `POST /api/v1/creative/jobs/{jobId}/delivery-packages` |  | yes | yes |  |  |
| `POST /api/v1/creative/jobs/{jobId}/delivery-packages/{id}/revoke` |  | yes | yes |  |  |
| `POST /api/v1/creative/jobs/{jobId}/delivery-packages/{id}/extend` |  | yes | yes |  |  |
| `GET /api/v1/creative/enquiries` | yes |  |  |  |  |
| `GET /api/v1/creative/enquiries/{id}` | yes |  |  |  |  |
| `POST /api/v1/creative/enquiries` |  | yes |  | yes |  |
| `PUT /api/v1/creative/enquiries/{id}` |  | yes |  | yes |  |
| `POST /api/v1/creative/enquiries/{id}/convert` |  | yes | yes | yes |  |
| `POST /api/v1/creative/enquiries/{id}/lost` |  | yes |  | yes |  |
| `POST /api/v1/creative/enquiries/{id}/reopen` |  | yes |  | yes |  |
| `GET /api/v1/creative/jobs/{jobId}/brief` | yes |  |  |  |  |
| `PUT /api/v1/creative/jobs/{jobId}/brief` |  | yes |  | yes |  |
| `GET /api/v1/creative/jobs/{jobId}/freelancers` |  |  |  |  | yes |
| `POST /api/v1/creative/jobs/{jobId}/freelancers` |  |  |  |  | yes |
| `PUT /api/v1/creative/jobs/{jobId}/freelancers/{id}` |  |  |  |  | yes |
| `DELETE /api/v1/creative/jobs/{jobId}/freelancers/{id}` |  |  |  |  | yes |
| `POST /api/v1/creative/jobs/{jobId}/freelancers/{id}/entries` |  |  |  |  | yes |
| `PUT /api/v1/creative/jobs/{jobId}/freelancers/{id}/entries/{entryId}` |  |  |  |  | yes |
| `DELETE /api/v1/creative/jobs/{jobId}/freelancers/{id}/entries/{entryId}` |  |  |  |  | yes |
| `POST /api/v1/creative/jobs/{jobId}/freelancers/{id}/entries/{entryId}/approve` |  |  |  |  | yes |
| `POST /api/v1/creative/jobs/{jobId}/freelancers/{id}/entries/{entryId}/reopen` |  |  |  |  | yes |
| `POST /api/v1/creative/jobs/{jobId}/freelancers/{id}/documents` |  |  |  |  | yes |
| `GET /api/v1/creative/jobs/{jobId}/freelancers/{id}/documents/{documentId}/file` |  |  |  |  | yes |
| `DELETE /api/v1/creative/jobs/{jobId}/freelancers/{id}/documents/{documentId}` |  |  |  |  | yes |
| `GET /api/v1/creative/jobs/{jobId}/plan` | yes |  |  |  |  |
| `POST /api/v1/creative/jobs/{jobId}/milestones` |  | yes | yes |  |  |
| `PUT /api/v1/creative/jobs/{jobId}/milestones/{id}` |  | yes | yes |  |  |
| `POST /api/v1/creative/jobs/{jobId}/milestones/{id}/complete` |  | yes | yes |  |  |
| `POST /api/v1/creative/jobs/{jobId}/milestones/{id}/reopen` |  | yes | yes |  |  |
| `DELETE /api/v1/creative/jobs/{jobId}/milestones/{id}` |  | yes | yes |  |  |
| `POST /api/v1/creative/jobs/{jobId}/tasks` |  | yes | yes |  |  |
| `PUT /api/v1/creative/jobs/{jobId}/tasks/{id}` |  | yes | yes |  |  |
| `POST /api/v1/creative/jobs/{jobId}/tasks/{id}/status` |  | yes | yes |  |  |
| `DELETE /api/v1/creative/jobs/{jobId}/tasks/{id}` |  | yes | yes |  |  |
| `GET /api/v1/creative/jobs/{jobId}/portal` |  | yes | yes | yes |  |
| `POST /api/v1/creative/jobs/{jobId}/portal` |  | yes | yes | yes |  |
| `PUT /api/v1/creative/jobs/{jobId}/portal` |  | yes | yes | yes |  |
| `DELETE /api/v1/creative/jobs/{jobId}/portal` |  | yes | yes | yes |  |
| `GET /api/v1/creative/reports/overview` |  |  |  |  | yes |
| `GET /api/v1/creative/reports/profitability` |  |  |  |  | yes |
| `GET /api/v1/creative/retainers` |  |  |  |  | yes |
| `GET /api/v1/creative/retainers/{id}` |  |  |  |  | yes |
| `POST /api/v1/creative/retainers` |  |  |  |  | yes |
| `PUT /api/v1/creative/retainers/{id}` |  |  |  |  | yes |
| `POST /api/v1/creative/retainers/{id}/jobs/{jobId}` |  |  |  |  | yes |
| `DELETE /api/v1/creative/retainers/{id}/jobs/{jobId}` |  |  |  |  | yes |
| `POST /api/v1/creative/retainers/{id}/bill` |  |  |  |  | yes |
| `GET /api/v1/creative/jobs/{jobId}/revisions` | yes |  |  |  |  |
| `GET /api/v1/creative/jobs/{jobId}/scope-changes` | yes |  |  |  |  |
| `POST /api/v1/creative/jobs/{jobId}/scope-changes` |  | yes | yes | yes |  |
| `POST /api/v1/creative/jobs/{jobId}/scope-changes/{id}/approve` |  | yes | yes | yes |  |
| `POST /api/v1/creative/jobs/{jobId}/scope-changes/{id}/reject` |  | yes | yes | yes |  |
| `POST /api/v1/creative/jobs/{jobId}/scope-changes/{id}/withdraw` |  | yes | yes | yes |  |
| `GET /api/v1/creative/templates` | yes |  |  |  |  |
| `GET /api/v1/creative/templates/{id}` | yes |  |  |  |  |
| `POST /api/v1/creative/templates` |  | yes | yes |  |  |
| `POST /api/v1/creative/templates/from-job/{jobId}` |  | yes | yes |  |  |
| `PUT /api/v1/creative/templates/{id}` |  | yes | yes |  |  |
| `DELETE /api/v1/creative/templates/{id}` |  | yes | yes |  |  |
| `POST /api/v1/creative/templates/{id}/apply` |  | yes | yes |  |  |

## 3. Public endpoints (no login)

These hold a secret token in the address. They are rate limited (120 requests a minute per client address for delivery and portal) and every one looks the record up through the token's own job and company.

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/creative/approve/{token}` | View a proof to approve |
| POST | `/api/v1/creative/approve/{token}/approve` | Approve |
| POST | `/api/v1/creative/approve/{token}/reject` | Reject / ask for changes |
| POST | `/api/v1/creative/approve/{token}/comments` | Client comment |
| GET | `/api/v1/creative/approve/delivery/{token}` | View a delivery package |
| GET | `/api/v1/creative/approve/delivery/{token}/files/{itemId}` | Download a delivery file |
| GET | `/api/v1/creative/approve/portal/{token}` | Client page |
| GET | `/api/v1/creative/approve/portal/{token}/proofs/{proofId}/file` | View a proof file from the client page |
| POST | `/api/v1/creative/approve/portal/{token}/proofs/{proofId}/approve` | Approve from the client page (if allowed) |
| POST | `/api/v1/creative/approve/portal/{token}/proofs/{proofId}/request-changes` | Ask for changes from the client page (if allowed) |

## 4. Starting roles

| Role | Permissions |
|---|---|
| PRODUCER | CREATIVE_READ, CREATIVE_PRODUCE, CUSTOMER_READ |
| CLIENT-SERVICE | CREATIVE_READ, CREATIVE_CLIENT, CUSTOMER_READ |
| FINANCE | CREATIVE_READ, CREATIVE_FINANCE, INVOICE_READ, CUSTOMER_READ, REPORT_VIEW |
| ADMIN | everything, not editable |

Metadata: CREATIVE_FINANCE (V1038) is marked SENSITIVE, module `creative`, grantable by ADMIN. CREATIVE_PRODUCE and CREATIVE_CLIENT (V1043) are NORMAL, module `creative`, grantable by ADMIN. CREATIVE_READ and CREATIVE_MANAGE are from the original module migration.

## 5. Things the matrix does not do

- The screens show buttons to anyone who can read. A person without the right permission gets a refusal (403) from the server, not a hidden button.
- A permission is checked per request from the user's token. A change takes effect when the token is refreshed.
- The assignee, person and task ids typed into a request are not checked against the company's user list on the server (a task is checked against the job).
- Row-level rules (for example "only my jobs") do not exist: anyone who can read can read every job in the company.
