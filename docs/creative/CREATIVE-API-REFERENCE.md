# Creative: API reference

Generated 2 December 2026 from the controllers. 107 endpoints (97 for signed-in staff, 10 public). Base URL `/api/v1/creative`. All staff endpoints need a bearer token, the company's `creative` module, and the permission shown. Responses use the platform envelope (`ApiResponse.success(...)`); errors carry `status`, `errorCode` and a message. The exact request and response shapes are the DTO records in `platform/.../creative/dto`; this page lists what each endpoint is for and the rules around it. Types are not repeated here to avoid drift.

## 1. Conventions

| Topic | Rule |
|---|---|
| Tenant | Taken from the caller's token. Never sent in the body. A record of another company is "not found" |
| Money | Decimal, excluding VAT, two decimals |
| Dates | ISO-8601. Report ranges use whole days in South African time |
| Files | Uploaded as base64 inside JSON, decoded and checked on the server, stored through the file service. Downloads set `nosniff` and `no-store` |
| Lists | Some lists are capped (assets 500, report 2 000 jobs, workload 5 000 tasks) and say so |
| Clearing a field | `PUT /jobs/{id}` takes an optional `clearFields` list (description, brief, dueDate, budget, quotedAmount, assignedTo, notes, clientEmail). A field omitted stays unchanged |
| Idempotency | Not provided. Repeating a create creates a second record, except where a unique rule stops it (retainer month, proof version, revision round, one quote per job) |
| Versioning | None. Treat the API as internal to the HandyFlow web app |

## 2. Status codes

| Code | Used for |
|---|---|
| 200 / 201 | Success |
| 400 | Invalid input or rule (see error code) |
| 401 | No or invalid token |
| 403 | Permission missing, or portal actions switched off |
| 404 | Not found, wrong company, deleted job, or unknown token |
| 409 | State conflict (invalid transition, closed job, already decided, duplicate) |
| 410 | Client link expired or withdrawn |
| 429 | Public endpoint rate limit (`RATE_LIMITED`) |
| 500 / 503 | Storage failure / customer service unavailable |

Error codes are listed in [Business rules](CREATIVE-BUSINESS-RULES.md), section 16.

## 3. Endpoints

| Method | Path | Who may call | Handler |
|---|---|---|---|
| GET | `/api/v1/creative/assets` | READ | `CreativeAssetController.list` |
| GET | `/api/v1/creative/assets/{id}` | READ | `CreativeAssetController.get` |
| POST | `/api/v1/creative/assets` | MANAGE or PRODUCE | `CreativeAssetController.create` |
| PUT | `/api/v1/creative/assets/{id}` | MANAGE or PRODUCE | `CreativeAssetController.update` |
| POST | `/api/v1/creative/assets/{id}/versions` | MANAGE or PRODUCE | `CreativeAssetController.addVersion` |
| GET | `/api/v1/creative/assets/{id}/versions/{versionNumber}/file` | READ | `CreativeAssetController.file` |
| DELETE | `/api/v1/creative/assets/{id}` | MANAGE or PRODUCE | `CreativeAssetController.delete` |
| GET | `/api/v1/creative/capacity` | READ | `CreativeCapacityController.get` |
| GET | `/api/v1/creative/summary` | READ | `CreativeController.getSummary` |
| GET | `/api/v1/creative/jobs` | READ | `CreativeController.getJobs` |
| GET | `/api/v1/creative/jobs/{id}` | READ | `CreativeController.getJob` |
| POST | `/api/v1/creative/jobs` | MANAGE or PRODUCE | `CreativeController.createJob` |
| PUT | `/api/v1/creative/jobs/{id}` | MANAGE or PRODUCE | `CreativeController.updateJob` |
| POST | `/api/v1/creative/jobs/{id}/action/{action}` | MANAGE or PRODUCE | `CreativeController.updateStatus` |
| DELETE | `/api/v1/creative/jobs/{id}` | MANAGE or PRODUCE | `CreativeController.deleteJob` |
| POST | `/api/v1/creative/jobs/{jobId}/quote` | MANAGE or FINANCE | `CreativeController.createQuote` |
| GET | `/api/v1/creative/jobs/{jobId}/quote` | READ | `CreativeController.getQuote` |
| POST | `/api/v1/creative/jobs/{jobId}/invoice` | MANAGE or FINANCE | `CreativeController.invoiceJob` |
| GET | `/api/v1/creative/jobs/{jobId}/proofs` | READ | `CreativeController.getProofs` |
| POST | `/api/v1/creative/jobs/{jobId}/proofs` | MANAGE or PRODUCE | `CreativeController.uploadProof` |
| GET | `/api/v1/creative/jobs/{jobId}/proofs/{proofId}/file` | READ | `CreativeController.getProofFile` |
| GET | `/api/v1/creative/jobs/{jobId}/proofs/{proofId}/certificate` | READ | `CreativeController.approvalCertificate` |
| POST | `/api/v1/creative/jobs/{jobId}/proofs/{proofId}/approvers` | MANAGE or PRODUCE or CLIENT | `CreativeController.configureApprovers` |
| POST | `/api/v1/creative/jobs/{jobId}/proofs/{proofId}/send` | MANAGE or PRODUCE or CLIENT | `CreativeController.sendProof` |
| POST | `/api/v1/creative/jobs/{jobId}/proofs/{proofId}/comments` | MANAGE or PRODUCE or CLIENT | `CreativeController.addTeamComment` |
| GET | `/api/v1/creative/jobs/{jobId}/deliverables` | READ | `CreativeController.getDeliverables` |
| GET | `/api/v1/creative/jobs/{jobId}/deliverables/{deliverableId}/file` | READ | `CreativeController.getDeliverableFile` |
| POST | `/api/v1/creative/jobs/{jobId}/deliverables` | MANAGE or PRODUCE | `CreativeController.addDeliverable` |
| GET | `/api/v1/creative/approve/{token}` | Public (secret link token) | `CreativeController.viewProofByToken` |
| POST | `/api/v1/creative/approve/{token}/approve` | Public (secret link token) | `CreativeController.approveProof` |
| POST | `/api/v1/creative/approve/{token}/reject` | Public (secret link token) | `CreativeController.rejectProof` |
| POST | `/api/v1/creative/approve/{token}/comments` | Public (secret link token) | `CreativeController.addClientComment` |
| GET | `/api/v1/creative/approve/delivery/{token}` | Public (secret link token) | `CreativeController.viewDelivery` |
| GET | `/api/v1/creative/approve/delivery/{token}/files/{itemId}` | Public (secret link token) | `CreativeController.downloadDelivery` |
| GET | `/api/v1/creative/approve/portal/{token}` | Public (secret link token) | `CreativeController.viewPortal` |
| GET | `/api/v1/creative/approve/portal/{token}/proofs/{proofId}/file` | Public (secret link token) | `CreativeController.portalProofFile` |
| POST | `/api/v1/creative/approve/portal/{token}/proofs/{proofId}/approve` | Public (secret link token) | `CreativeController.portalApprove` |
| POST | `/api/v1/creative/approve/portal/{token}/proofs/{proofId}/request-changes` | Public (secret link token) | `CreativeController.portalRequestChanges` |
| GET | `/api/v1/creative/jobs/{jobId}/costing` | READ | `CreativeCostingController.get` |
| PUT | `/api/v1/creative/jobs/{jobId}/costing/rate` | FINANCE | `CreativeCostingController.setRate` |
| POST | `/api/v1/creative/jobs/{jobId}/costing/time` | MANAGE or PRODUCE or CLIENT | `CreativeCostingController.addTime` |
| PUT | `/api/v1/creative/jobs/{jobId}/costing/time/{id}` | MANAGE or PRODUCE or CLIENT | `CreativeCostingController.updateTime` |
| DELETE | `/api/v1/creative/jobs/{jobId}/costing/time/{id}` | MANAGE or PRODUCE or CLIENT | `CreativeCostingController.deleteTime` |
| POST | `/api/v1/creative/jobs/{jobId}/costing/costs` | FINANCE | `CreativeCostingController.addCost` |
| PUT | `/api/v1/creative/jobs/{jobId}/costing/costs/{id}` | FINANCE | `CreativeCostingController.updateCost` |
| DELETE | `/api/v1/creative/jobs/{jobId}/costing/costs/{id}` | FINANCE | `CreativeCostingController.deleteCost` |
| GET | `/api/v1/creative/jobs/{jobId}/delivery-packages` | READ | `CreativeDeliveryController.list` |
| POST | `/api/v1/creative/jobs/{jobId}/delivery-packages` | MANAGE or PRODUCE | `CreativeDeliveryController.create` |
| POST | `/api/v1/creative/jobs/{jobId}/delivery-packages/{id}/revoke` | MANAGE or PRODUCE | `CreativeDeliveryController.revoke` |
| POST | `/api/v1/creative/jobs/{jobId}/delivery-packages/{id}/extend` | MANAGE or PRODUCE | `CreativeDeliveryController.extend` |
| GET | `/api/v1/creative/enquiries` | READ | `CreativeEnquiryController.list` |
| GET | `/api/v1/creative/enquiries/{id}` | READ | `CreativeEnquiryController.get` |
| POST | `/api/v1/creative/enquiries` | MANAGE or CLIENT | `CreativeEnquiryController.create` |
| PUT | `/api/v1/creative/enquiries/{id}` | MANAGE or CLIENT | `CreativeEnquiryController.update` |
| POST | `/api/v1/creative/enquiries/{id}/convert` | MANAGE or PRODUCE or CLIENT | `CreativeEnquiryController.convert` |
| POST | `/api/v1/creative/enquiries/{id}/lost` | MANAGE or CLIENT | `CreativeEnquiryController.lost` |
| POST | `/api/v1/creative/enquiries/{id}/reopen` | MANAGE or CLIENT | `CreativeEnquiryController.reopen` |
| GET | `/api/v1/creative/jobs/{jobId}/brief` | READ | `CreativeEnquiryController.getBrief` |
| PUT | `/api/v1/creative/jobs/{jobId}/brief` | MANAGE or CLIENT | `CreativeEnquiryController.saveBrief` |
| GET | `/api/v1/creative/jobs/{jobId}/freelancers` | FINANCE | `CreativeFreelancerController.get` |
| POST | `/api/v1/creative/jobs/{jobId}/freelancers` | FINANCE | `CreativeFreelancerController.add` |
| PUT | `/api/v1/creative/jobs/{jobId}/freelancers/{id}` | FINANCE | `CreativeFreelancerController.update` |
| DELETE | `/api/v1/creative/jobs/{jobId}/freelancers/{id}` | FINANCE | `CreativeFreelancerController.delete` |
| POST | `/api/v1/creative/jobs/{jobId}/freelancers/{id}/entries` | FINANCE | `CreativeFreelancerController.addEntry` |
| PUT | `/api/v1/creative/jobs/{jobId}/freelancers/{id}/entries/{entryId}` | FINANCE | `CreativeFreelancerController.updateEntry` |
| DELETE | `/api/v1/creative/jobs/{jobId}/freelancers/{id}/entries/{entryId}` | FINANCE | `CreativeFreelancerController.deleteEntry` |
| POST | `/api/v1/creative/jobs/{jobId}/freelancers/{id}/entries/{entryId}/approve` | FINANCE | `CreativeFreelancerController.approve` |
| POST | `/api/v1/creative/jobs/{jobId}/freelancers/{id}/entries/{entryId}/reopen` | FINANCE | `CreativeFreelancerController.reopen` |
| POST | `/api/v1/creative/jobs/{jobId}/freelancers/{id}/documents` | FINANCE | `CreativeFreelancerController.addDocument` |
| GET | `/api/v1/creative/jobs/{jobId}/freelancers/{id}/documents/{documentId}/file` | FINANCE | `CreativeFreelancerController.documentFile` |
| DELETE | `/api/v1/creative/jobs/{jobId}/freelancers/{id}/documents/{documentId}` | FINANCE | `CreativeFreelancerController.deleteDocument` |
| GET | `/api/v1/creative/jobs/{jobId}/plan` | READ | `CreativePlanController.get` |
| POST | `/api/v1/creative/jobs/{jobId}/milestones` | MANAGE or PRODUCE | `CreativePlanController.addMilestone` |
| PUT | `/api/v1/creative/jobs/{jobId}/milestones/{id}` | MANAGE or PRODUCE | `CreativePlanController.updateMilestone` |
| POST | `/api/v1/creative/jobs/{jobId}/milestones/{id}/complete` | MANAGE or PRODUCE | `CreativePlanController.completeMilestone` |
| POST | `/api/v1/creative/jobs/{jobId}/milestones/{id}/reopen` | MANAGE or PRODUCE | `CreativePlanController.reopenMilestone` |
| DELETE | `/api/v1/creative/jobs/{jobId}/milestones/{id}` | MANAGE or PRODUCE | `CreativePlanController.deleteMilestone` |
| POST | `/api/v1/creative/jobs/{jobId}/tasks` | MANAGE or PRODUCE | `CreativePlanController.addTask` |
| PUT | `/api/v1/creative/jobs/{jobId}/tasks/{id}` | MANAGE or PRODUCE | `CreativePlanController.updateTask` |
| POST | `/api/v1/creative/jobs/{jobId}/tasks/{id}/status` | MANAGE or PRODUCE | `CreativePlanController.setTaskStatus` |
| DELETE | `/api/v1/creative/jobs/{jobId}/tasks/{id}` | MANAGE or PRODUCE | `CreativePlanController.deleteTask` |
| GET | `/api/v1/creative/jobs/{jobId}/portal` | MANAGE or PRODUCE or CLIENT | `CreativePortalController.get` |
| POST | `/api/v1/creative/jobs/{jobId}/portal` | MANAGE or PRODUCE or CLIENT | `CreativePortalController.create` |
| PUT | `/api/v1/creative/jobs/{jobId}/portal` | MANAGE or PRODUCE or CLIENT | `CreativePortalController.update` |
| DELETE | `/api/v1/creative/jobs/{jobId}/portal` | MANAGE or PRODUCE or CLIENT | `CreativePortalController.revoke` |
| GET | `/api/v1/creative/reports/overview` | FINANCE | `CreativeReportController.overview` |
| GET | `/api/v1/creative/reports/profitability` | FINANCE | `CreativeReportController.profitability` |
| GET | `/api/v1/creative/retainers` | FINANCE | `CreativeRetainerController.list` |
| GET | `/api/v1/creative/retainers/{id}` | FINANCE | `CreativeRetainerController.get` |
| POST | `/api/v1/creative/retainers` | FINANCE | `CreativeRetainerController.create` |
| PUT | `/api/v1/creative/retainers/{id}` | FINANCE | `CreativeRetainerController.update` |
| POST | `/api/v1/creative/retainers/{id}/jobs/{jobId}` | FINANCE | `CreativeRetainerController.link` |
| DELETE | `/api/v1/creative/retainers/{id}/jobs/{jobId}` | FINANCE | `CreativeRetainerController.unlink` |
| POST | `/api/v1/creative/retainers/{id}/bill` | FINANCE | `CreativeRetainerController.bill` |
| GET | `/api/v1/creative/jobs/{jobId}/revisions` | READ | `CreativeScopeController.revisions` |
| GET | `/api/v1/creative/jobs/{jobId}/scope-changes` | READ | `CreativeScopeController.list` |
| POST | `/api/v1/creative/jobs/{jobId}/scope-changes` | MANAGE or PRODUCE or CLIENT | `CreativeScopeController.create` |
| POST | `/api/v1/creative/jobs/{jobId}/scope-changes/{id}/approve` | MANAGE or PRODUCE or CLIENT | `CreativeScopeController.approve` |
| POST | `/api/v1/creative/jobs/{jobId}/scope-changes/{id}/reject` | MANAGE or PRODUCE or CLIENT | `CreativeScopeController.reject` |
| POST | `/api/v1/creative/jobs/{jobId}/scope-changes/{id}/withdraw` | MANAGE or PRODUCE or CLIENT | `CreativeScopeController.withdraw` |
| GET | `/api/v1/creative/templates` | READ | `CreativeTemplateController.list` |
| GET | `/api/v1/creative/templates/{id}` | READ | `CreativeTemplateController.get` |
| POST | `/api/v1/creative/templates` | MANAGE or PRODUCE | `CreativeTemplateController.create` |
| POST | `/api/v1/creative/templates/from-job/{jobId}` | MANAGE or PRODUCE | `CreativeTemplateController.fromJob` |
| PUT | `/api/v1/creative/templates/{id}` | MANAGE or PRODUCE | `CreativeTemplateController.update` |
| DELETE | `/api/v1/creative/templates/{id}` | MANAGE or PRODUCE | `CreativeTemplateController.delete` |
| POST | `/api/v1/creative/templates/{id}/apply` | MANAGE or PRODUCE | `CreativeTemplateController.apply` |

## 4. Notes on particular endpoints

| Endpoint | Note |
|---|---|
| `POST /jobs/{id}/action/{action}` | `action` is START, SEND, REVISE, APPROVE, DELIVER or CANCEL (case-insensitive). REVISE accepts an optional reason in the body and writes a revision round |
| `POST /jobs/{jobId}/proofs` | Body carries file name, base64 content and optional preview image. The version is the next number. Row lock on the job so two uploads queue |
| `POST /jobs/{jobId}/proofs/{proofId}/approvers` | Single, sequential or parallel; staging before send |
| `GET /jobs/{jobId}/proofs/{proofId}/certificate` | PDF; re-hashes the stored file; audited |
| `POST /jobs/{jobId}/quote` | Creates a DRAFT quote in Invoicing. 409 if one exists |
| `POST /jobs/{jobId}/invoice` | Optional `percent`; quote must be ACCEPTED |
| `PUT /jobs/{jobId}/costing/rate` | Finance only; sets the default rate for new entries |
| `GET /jobs/{jobId}/costing` | Returns `moneyHidden: true` and no money fields without CREATIVE_FINANCE |
| `POST /jobs/{jobId}/freelancers/{id}/entries/{entryId}/approve` | Fixes rate and exchange rate; reopen to edit |
| `GET /reports/profitability` | Query: `from`, `to`, `groupBy=CLIENT\|TYPE\|JOB` |
| `GET /capacity` | Query: `weeks` (1 to 8), `hoursPerWeek` (1 to 168) |
| `POST /retainers/{id}/bill` | Body: `period`, a month such as `2026-11`; creates a draft invoice; second call for the same month is 409 |
| `POST /templates/{id}/apply` | Body: `jobId` and optional `startDate`; adds tasks, creates milestones |
| `POST /templates/from-job/{jobId}` | Saves the job's plan as a template |
| `GET /assets` | Query: text, tag, kind, job, customer; newest 500 |
| `/approve/...` (public) | Token in the path; 64 hex characters; wrong length is 404; expired is 410 |

## 5. Calling from another system

There is no integration API. Creative is meant to be driven by the HandyFlow web app. If an integration is needed later, add a dedicated, versioned controller with its own permission rather than reusing these (see [Architecture](CREATIVE-ARCHITECTURE.md), section 8).
