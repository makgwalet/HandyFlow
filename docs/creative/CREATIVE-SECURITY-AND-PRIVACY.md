# Creative: security and privacy

Written from the code on 2 December 2026. This is a description of controls and gaps, not a certification and not legal advice. Nothing was penetration-tested.

## 1. Summary of controls

| Area | Control |
|---|---|
| Authentication | Staff endpoints need a signed-in user token |
| Authorisation | `@PreAuthorize` on every staff endpoint; permission matrix tested by reflection |
| Tenant isolation | Tenant from the token; every repository method filters by tenant; sub-records are fetched through their parent job and tenant |
| Module licence | Path filter by subscription plus `FeatureGuard.requireModule("creative")` |
| Client access | Secret tokens (256 random bits), expiry, withdrawal, rate limit |
| Files | Type allow-list, content check, size limit, safe content type, `nosniff`, `no-store`, checksum |
| Audit | 70-odd named events through the audit trail |
| Money visibility | Costing response strips money without CREATIVE_FINANCE |
| Escaping | Email templates escape client-supplied text (tested) |

## 2. Tenant isolation

- Defect C1 (patch 0245): proof lookups by id alone let one company reach another's proof. Fixed; `CreativeServiceProofOwnershipTest` pins it. The same class of defect existed in the certificate generator and `findJob` returning deleted jobs; both fixed (0257, 0251).
- Rule going forward: **never load a child by its own id alone.** Load the job for the tenant, then the child for that job.
- Tests that check this: `CreativeServiceProofOwnershipTest`, and "another job's entry is not found" cases in the costing, plan, freelancer, scope and portal service tests.
- Not verified: no database-level row security; isolation is in application queries.

## 3. Secret links

| Link | Holder can | Lifetime | Revocation |
|---|---|---|---|
| Proof approval | Open one proof, comment, approve or reject | Approvals engine rules | Engine |
| Delivery package | Download that package's files | 14 days default, 1 to 90 | Withdraw (final) or extend |
| Client page | See one job's status (and act if enabled) | 30 days default, 1 to 365 | Withdraw, or make a new link |

- Anyone holding a link can use it. There is no password and no per-person identity. Do not send links to shared mailboxes for sensitive work. Use short lifetimes.
- A new client-page link withdraws the previous one at once.
- Token comparison is by lookup of a unique value; a wrongly sized token is rejected before lookup.
- Rate limit 120 per minute per client address on delivery and portal. Not verified: behaviour behind a proxy depends on how the client address is derived (`getClientIp`).
- Links appear in emails and in browser history. Treat them as credentials.

## 4. Files

- Allowed types only; contents checked against the extension; SVG and HTML refused (they can run script); programs refused. The sender's content type is ignored.
- Files are served with `X-Content-Type-Options: nosniff` and `Cache-Control: no-store`; legacy oddly named files are download-only.
- Checksums (SHA-256) make delivery packages and approval certificates pin the exact file.
- **No virus scan** in Creative. The platform has a scanner hook (`DocumentScanner`, ClamAV adapter in patch 0270) used by the documents module; Creative does not call it. This is a gap for client-supplied uploads. Delivering infected files to clients is a reputational risk; add the hook in `CreativeFileRules` callers if needed.
- Storage default is the database. Backups of the database therefore include client files.
- Deleting a job or asset hides it; stored files remain.

## 5. Audit trail

Everything staff do that changes data, plus downloads of deliverables, assets, delivery files and freelancer documents, and client-link use. See [Operations runbook](CREATIVE-OPERATIONS-RUNBOOK.md), section 4, for the events. Notes:

- Proof previews are not logged (too noisy).
- A failure to write an audit entry on a client page view is logged and never stops the client.
- Client approvals are evidenced by the approvals engine (name, email, address) and by the audit trail (typed name).
- Role and permission changes go to the access log, not the Creative audit.
- Not verified: audit retention and tamper protection are properties of the audit trail module.

## 6. Personal information (POPIA)

Creative holds personal information about **clients and their contacts** (names, emails), **staff** (names, hours, rates), and **freelancers** (names, rates, supporting invoices that may carry bank or tax details). It is not special personal information by design, but uploaded files can contain anything.

| Topic | State |
|---|---|
| Purpose | Running the work, approving it, billing it. Do not reuse for marketing without a basis |
| Minimisation | Client page and delivery pages show no staff or cost data. Costing hides money from non-finance users |
| Access | Role-based; finance data limited to CREATIVE_FINANCE |
| Retention | **No automatic retention or deletion.** Jobs are soft-deleted; files stay stored. A company that must erase must do it with the platform's data-subject process; Creative has no erase function |
| Subject access | No dedicated export. Reports and CSV cover cost data; files must be gathered by hand |
| Cross-border | Depends on where the database, file store and mail provider run. Not set by Creative |
| Operators | The platform's email provider sees client emails and links |
| AI | None. No data is sent to an AI provider |
| Freelancer documents | May hold bank details. Restricted to FINANCE; downloads audited |

Recommended: add a retention rule for old proofs and delivery files, and an erase path, before onboarding clients with strict requirements. Decide the information officer's process outside the product.

## 7. Known gaps (security-relevant)

1. Client approving or rejecting via the emailed link bypasses the job status rules (can act on a cancelled job).
2. Assignee, person and task ids in requests are not checked against the company's users.
3. Job responses show budget and quoted amount to any reader.
4. No virus scan on Creative uploads.
5. Client links are bearer tokens with no second factor.
6. No per-user "my jobs only" restriction.
7. Files held in the main database by default.
8. UI shows buttons the user may not use (server refuses).
9. Base64-in-JSON uploads make large files heavy on memory.

## 8. Reporting a problem

Treat any cross-company data exposure as an incident: withdraw affected links, rotate nothing in Creative (tokens are per link), preserve the audit trail, and tell the platform owner.
