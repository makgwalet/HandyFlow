# Recruitment Agency – changelog

## Hardening patch (2026-12-02) – migration V1057

Fixes audit findings F1, F2, F3, F4, F6, F8, F9, F11 (see RECRUITMENT-AGENCY-AUDIT-2026-12-02.md).

| Area | Change |
|---|---|
| Permissions | All 32 endpoints use RECRUITMENTAGENCY_* permissions (none use USER_*). New: CANDIDATE_READ, CV, PLACEMENT_MANAGE, BILLING_MANAGE, AUDIT. Granted to MANAGE/ADMIN roles and templates by V1057 (AUDIT: ADMIN only). |
| Stage control | Advance accepts only SUBMITTED, CLIENT_REVIEW, CLIENT_INTERVIEW, OFFERED. PLACED only via Mark placed. Finished placements cannot move. |
| Placing | One placement per press (row lock), once only, role must be OPEN/ON_HOLD, the fee % actually used is stored on the placement. |
| Payments | Invoice must be sent, no overpayment, no payment while a credit note is pending, row lock, idempotency key (repeat = no second payment), journal keyed on the payment. |
| Versions | Optimistic-lock `version` on requisitions, candidates, placements, invoices. |
| Portal | Internal notes are never sent to clients. |
| CVs | Download needs RECRUITMENTAGENCY_CV, uses the scoped evidence download, real filename and type, nosniff header; every upload/download is logged (`reca_cv_access_log`), readable at GET /candidates/{id}/cv-access (AUDIT). |
| Scheduler | Guarantee sweep runs on one instance only (lease), one transaction per company, one company failing no longer stops the rest. |
| Frontend | Stage dropdown matches the rules, errors shown, Record payment only when payable, payment form sends a key. |

Not changed: F5 (ledger failures swallowed), F7 (claim/credit-note process), F10, F13, F14-F18; guarantee end date still counts from the placement date.

Next free migration: V1058.
