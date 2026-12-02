# Creative: change log

One line per patch. Detail is in the [audit and build notes](CREATIVE-AUDIT-2026-12-01.md), sections 4 and 10 to 31. Migrations in brackets.

| Patch | Change |
|---|---|
| 0245 | Fixed cross-tenant access to proofs (C1); five isolation tests; the audit document |
| 0246 | Not described in the build notes (not listed here to avoid guessing) |
| 0247 | Files out of the database into file storage, with type, signature and size checks; staff proof preview and deliverable download (C2, C4, C11) [V1029] |
| 0248 | Job status rules, audit events, clear-a-field updates, configurable base URL, upload locking (C3, C5 to C8) |
| 0249 | Draft quote in Invoicing from a job; customer link on jobs [V1030] |
| 0250 | Invoice (deposit or balance) from the accepted quote; job becomes INVOICED |
| 0251 | Enquiries and structured briefs; deleted jobs no longer readable (C12) [V1031] |
| 0252 | Work plan: milestones and tasks [V1032] |
| 0253 | Time, other costs, margin and budget [V1033] |
| 0254 | Revision rounds and scope changes [V1034] |
| 0255 | Asset library with immutable versions [V1035] |
| 0256 | Delivery packages with expiring client links [V1036] |
| 0257 | Version-locked approval certificate; certificate endpoint (C9) |
| 0258 | Profitability report |
| 0259 | Retainers with monthly draft invoices [V1037] |
| 0260 | Studio overview |
| 0261 | CREATIVE_FINANCE permission [V1038] |
| 0262 | Costing tab without money for people without finance |
| 0263 | Workload |
| 0264 | Job templates [V1039] |
| 0265 | Client page (per-job link) [V1040] |
| 0266 | Freelancer cost tracking; billable flag on time [V1041] |
| 0267 | Starting roles; rename, clone, delete roles [V1042] |
| 0268 | CREATIVE_PRODUCE and CREATIVE_CLIENT; authority matrix test [V1043] |
| 0269 | (Compliance tender) preference points corrected. Not Creative |
| 0270 | (Documents) ClamAV scanner adapter. Not Creative |
| 0271 | This documentation set |
| 0295 | Screen polish and a blank-screen fix (frontend only). See below |

Patches 0222 to 0244 belong to other modules. Apply all in order.

## 0295: screen polish and a blank-screen fix (frontend only)

- **Blank screens fixed.** The app's API client already removes the server's outer wrapper. Overview, Workload, Reports, the retainer and asset detail views, and the job's Plan, Costing, Scope, Freelancer, Client page, Delivery, Brief and Template parts read one level too deep, so they showed nothing (and went blank again after each save). They now read the reply correctly. If you saw empty panels on these screens, this is why.
- **Job count tiles and "New Job" only on Jobs.** They were showing above every Creative section.
- **Look and feel.** Status words are now chips (enquiries, asset kinds, ended retainers); empty lists explain what goes there; a retainer shows hours used as a bar; money no longer breaks across lines in the Reports table on a phone; the job window is wider and its tabs scroll instead of being cut off; name and email boxes on the client approval page stack on a phone.
- **Looked at (screenshots of the real app against made-up data; light and dark at desktop width, light at phone width):** Jobs list, job window (Details, Plan, Costing), Overview, Enquiries, Workload, Assets, Retainers, Reports, client proof approval page. **Not looked at:** the Scope, Proofs, Brief, Deliverables, Delivery and Client page tabs, the create forms, the pipeline view, the client portal and delivery pages, and the new-job form.
- No Java was changed.

