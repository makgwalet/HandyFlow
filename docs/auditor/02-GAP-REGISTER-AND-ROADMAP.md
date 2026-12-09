# External Auditor — gaps, parity matrix and proposed roadmap

Source plan: the Auditor module plan you supplied. Nothing below is built yet.

## Feature parity (plan vs repository)

| Capability | Backend | Front end | Database | Permissions | Tests | Decision |
|---|---|---|---|---|---|---|
| Client invitations, expiry, revoke | Yes | Business side yes | Yes | `EXTERNAL_AUDIT_INVITE` | Yes | **Keep; fix F1** |
| Auditor portal login | Yes | Yes | Shared `PortalUser` | `PORTAL_USER` | Yes | **Keep; fix F1, F6; MFA not checked** |
| Engagement-specific access | Yes (access ends when not ACTIVE) | Yes | Yes | One permission for all actions | Yes | **Keep; split permissions (F3)** |
| Evidence requests | Yes (rounds, approve, send back) | Yes | Yes | Internal Audit's `AUDIT_MANAGE/ADMIN` | Yes | **Keep; fix F3** |
| Evidence sharing | Yes | Yes | Yes, not per engagement | `AUDIT_ADMIN` | Yes | **Keep; add engagement scope (F2)** |
| Queries | Yes | Yes | Yes | `AUDIT_MANAGE/ADMIN` | Yes | **Keep; fix F3** |
| Internal Audit findings, private by default | Yes (SHARED only) | Yes | Yes | n/a | Yes | **Keep** |
| Firm, offices, staff, methodology | No | No | No | No | No | **Build** |
| Client acceptance, independence | No | No | No | No | No | **Build** |
| Engagement lifecycle (plan in your doc) | Partial (4 states, client side) | Partial | Partial | Partial | Partial | **Extend; do not replace** |
| Planning, materiality, risk | No | No | No | No | No | **Build** |
| PBC with firm-side tracking | Partial (requests exist, no firm view) | No | Partial | No | Partial | **Extend** |
| Workpapers, review, sign-off | No | No | No | No | No | **Build** |
| Sampling, testing, exceptions | No | No | No | No | No | **Build** (judgmental first) |
| TB / GL import, mapping, analytics | No | No | No | No | No | **Build** (snapshot, never edit source) |
| Findings, misstatements, reporting | No (only shared Internal Audit findings) | No | No | No | No | **Build** |
| Quality management (ISQM-related) | No | No | No | No | No | **Build later; design for it now** |
| Group audit, AI, SSO, billing tiers | No | No | No | No | No | **Later** |

## Proposed order

Each step is a patch (or a few) in the same style as the Collections work: off by default or behaviour-preserving, checked locally, changelog with honest limits.

**A. Fix what exists (small, safe, first)**
1. A1 Existing account can accept a new invite (F1) and attach the grant; test with two businesses.
2. A2 Engagement scope on shares, with existing shares left visible to engagement-less grants exactly as today (F2).
3. A3 Own permissions for the external side: new `EXTERNAL_AUDIT_*` set (READ, MANAGE, EVIDENCE_REQUEST, EVIDENCE_REVIEW, SHARE, ENGAGEMENT_MANAGE), granted by migration to every role that today holds the old authority, so nobody loses access; then endpoints accept the new ones. Removing the Internal Audit overlap is a second step after you confirm roles (F3).
4. A4 Endpoint-level tests as a user of another tenant, and request numbering retry (F7, F4).

**B. Firm workspace foundation (needs decision D1 first)**: firm, offices, firm members and roles, audit client register (entities, contacts), link from a business's grant to a firm, firm-scoped authorisation, append-only engagement history.

**C. Engagement core**: acceptance and continuance, independence declarations, engagement lifecycle with the states in your plan, team assignment, maker-checker.

**D. Planning**: materiality (versioned, with GL thresholds), risk with documented override, audit programme, account mapping.

**E. Evidence and workpapers**: PBC firm view and checklist, evidence index and versions, workpapers with the DRAFT → LOCKED lifecycle, review notes, testing and judgmental sampling.

**F. Financial audit**: TB and GL import snapshots, lead schedules, reconciliation, journal tests.

**G. Findings and reporting**: misstatements, management responses, completion, representation letters, report approval and issue.

**H. Quality management, group audit, analytics, AI, enterprise**: later; the tables in B to G leave room for them.

## Standing rules for the build (from your plan and earlier decisions)

Off by default or behaviour-preserving; no legal or standards-conformity claims (standards references are labels, a firm's counsel confirms); never a second general ledger (imports are snapshots); signed records are never edited in place; the client portal never sees firm workpapers or review notes; Internal Audit findings stay private unless explicitly shared; client portal users do not use paid seats; no prices, tiers or limits invented beyond what you give (your plan's ZAR prices are labelled hypotheses and I would not put them in billing until you confirm).

## Update after the market scan (0578)

See `05-MARKET-SCAN.md`. The scan found the roadmap above lacks several features most audit software has: engagement letters, roll-forward of the prior-year file, a firm-level methodology and template library, external confirmations, statistical sampling, flux analysis, engagement quality review, going concern and subsequent events checklists, time and budget tracking, and file assembly with a lock and retention date. Proposed placement is in that document; the step order above is unchanged until you confirm it.
